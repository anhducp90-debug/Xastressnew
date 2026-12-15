using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;
using Xunit;

namespace SmartCleaner.Tests;

public class ClassifierTests
{
    private static readonly KnownFolders Win = new()
    {
        WindowsDir = @"C:\Windows",
        SystemDrive = "C:",
        ProgramFiles = @"C:\Program Files",
        ProgramFilesX86 = @"C:\Program Files (x86)",
        ProgramData = @"C:\ProgramData",
        UsersRoot = @"C:\Users",
        UserProfile = @"C:\Users\an",
        LocalAppData = @"C:\Users\an\AppData\Local",
        RoamingAppData = @"C:\Users\an\AppData\Roaming",
        Temp = @"C:\Users\an\AppData\Local\Temp",
        Downloads = @"C:\Users\an\Downloads",
    };

    private static Classifier Create(params string[] exclusions) => new(RuleSet.LoadDefault(), Win, exclusions, '\\');

    /// <summary>Simulates the scanner: classifies each directory level from the root down.</summary>
    private static DirContext Dir(Classifier c, string path)
    {
        var parts = path.Split('\\', StringSplitOptions.RemoveEmptyEntries);
        var current = parts[0];
        var ctx = c.ClassifyRoot(parts[0] + "\\");
        for (var k = 1; k < parts.Length; k++)
        {
            var next = current + "\\" + parts[k];
            ctx = c.ClassifyDirectory(next, parts[k], ctx, k == 1);
            current = next;
        }
        return ctx;
    }

    [Theory]
    [InlineData(@"C:\Windows\System32", Category.Protected)]
    [InlineData(@"C:\Windows\WinSxS\amd64_x", Category.Protected)]
    [InlineData(@"C:\Program Files\App", Category.Application)]
    [InlineData(@"C:\ProgramData\Foo", Category.Application)]
    [InlineData(@"C:\Users\an\Documents\Work", Category.Personal)]
    [InlineData(@"C:\Users\an\Downloads", Category.Personal)]
    [InlineData(@"C:\Users\an\AppData\Local\SomeApp", Category.Application)]
    [InlineData(@"C:\Users\Default\Desktop", Category.Application)]
    [InlineData(@"C:\Users\an\AppData\Local\Temp\sub", Category.SystemJunk)]
    [InlineData(@"C:\Windows\Temp", Category.SystemJunk)]
    [InlineData(@"C:\Windows\SoftwareDistribution\Download\abc", Category.SystemJunk)]
    [InlineData(@"C:\Users\an\AppData\Local\Google\Chrome\User Data\Default\Cache\Cache_Data", Category.SystemJunk)]
    [InlineData(@"C:\Users\an\AppData\Local\Google\Chrome\User Data\Profile 2\Code Cache", Category.SystemJunk)]
    [InlineData(@"C:\Users\an\AppData\Local\Google\Chrome\User Data\Default\Login Data Dir", Category.Application)]
    [InlineData(@"C:\Users\an\source\repo\node_modules\lodash", Category.Application)]
    [InlineData(@"C:\System Volume Information", Category.Protected)]
    [InlineData(@"D:\Photos\2020", Category.Personal)]
    [InlineData(@"D:\SteamLibrary\steamapps", Category.Application)]
    [InlineData(@"C:\SomeRandomTool", Category.Application)]
    public void Directories_are_classified(string path, Category expected)
    {
        Assert.Equal(expected, Dir(Create(), path).Category);
    }

    [Fact]
    public void Exclusion_wins_over_everything()
    {
        var c = Create(@"C:\Users\an\AppData\Local\Temp\keep");
        Assert.Equal(Category.UserExcluded, Dir(c, @"C:\Users\an\AppData\Local\Temp\keep\x").Category);
    }

    [Fact]
    public void Root_system_files_are_protected()
    {
        var c = Create();
        var root = c.ClassifyRoot(@"C:\");
        var (cat, _, _) = c.ClassifyFile(@"C:\", "pagefile.sys", FileAttributes.Hidden | FileAttributes.System, root, true);
        Assert.Equal(Category.Protected, cat);
        (cat, _, _) = c.ClassifyFile(@"C:\", "hiberfil.sys", FileAttributes.Normal, root, true);
        Assert.Equal(Category.Protected, cat);
    }

    [Fact]
    public void Memory_dump_in_windows_is_junk_but_other_windows_files_are_not()
    {
        var c = Create();
        var win = Dir(c, @"C:\Windows");
        Assert.True(win.HasFileRules);
        var (cat, rule, _) = c.ClassifyFile(@"C:\Windows", "MEMORY.DMP", FileAttributes.Normal, win, false);
        Assert.Equal(Category.SystemJunk, cat);
        Assert.Equal("crash-dumps", c.JunkRules[rule].Id);
        (cat, _, _) = c.ClassifyFile(@"C:\Windows", "explorer.exe", FileAttributes.Normal, win, false);
        Assert.Equal(Category.Protected, cat);
    }

    [Fact]
    public void Thumbcache_pattern_only_matches_cache_files()
    {
        var c = Create();
        var explorer = Dir(c, @"C:\Users\an\AppData\Local\Microsoft\Windows\Explorer");
        Assert.Equal(Category.SystemJunk, explorer.Category);
        Assert.Equal(Category.SystemJunk, c.ClassifyFile("x", "thumbcache_256.db", FileAttributes.Normal, explorer, false).Category);
        Assert.Equal(Category.Application, c.ClassifyFile("x", "ExplorerStartupLog.etl", FileAttributes.Normal, explorer, false).Category);
    }

    [Fact]
    public void Personal_files_get_kind_and_installers_detected_in_downloads()
    {
        var c = Create();
        var dl = Dir(c, @"C:\Users\an\Downloads");
        Assert.True(dl.InDownloads);
        Assert.Equal(FileKind.Installer, c.ClassifyFile("x", "vlc-3.0.exe", FileAttributes.Normal, dl, false).Kind);
        var docs = Dir(c, @"C:\Users\an\Documents");
        Assert.Equal(FileKind.Executable, c.ClassifyFile("x", "tool.exe", FileAttributes.Normal, docs, false).Kind);
        Assert.Equal(FileKind.Document, c.ClassifyFile("x", "Báo cáo.DOCX", FileAttributes.Normal, docs, false).Kind);
        Assert.Equal(FileKind.Video, c.ClassifyFile("x", "clip.mkv", FileAttributes.Normal, docs, false).Kind);
        // desktop.ini (System attribute) is never personal data.
        Assert.Equal(Category.Protected, c.ClassifyFile("x", "desktop.ini", FileAttributes.System | FileAttributes.Hidden, docs, false).Category);
    }

    [Fact]
    public void Junk_rule_inside_program_files_overrides_application()
    {
        var c = Create();
        var ctx = Dir(c, @"C:\Program Files (x86)\Steam\steamapps\shadercache\123");
        Assert.Equal(Category.SystemJunk, ctx.Category);
    }

    [Fact]
    public void Default_rules_are_valid()
    {
        var rules = RuleSet.LoadDefault();
        Assert.NotEmpty(rules.Junk);
        Assert.Equal(rules.Junk.Count, rules.Junk.Select(j => j.Id).Distinct().Count());
        Assert.All(rules.Junk, j => Assert.NotEmpty(j.Paths.Concat(j.Files)));
    }
}
