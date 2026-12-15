using System.Buffers.Binary;
using System.Text;
using SmartCleaner.Core.Analysis;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Cleanup;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Scanning;
using SmartCleaner.Core.Usage;
using Xunit;

namespace SmartCleaner.Tests;

public sealed class TempTree : IDisposable
{
    public string Root { get; } = Path.Combine(Path.GetTempPath(), "sc-test-" + Guid.NewGuid().ToString("N"));
    public TempTree() => Directory.CreateDirectory(Root);

    public string File(string rel, int size, byte fill = 1)
    {
        var p = Path.Combine(Root, rel);
        Directory.CreateDirectory(Path.GetDirectoryName(p)!);
        var data = new byte[size];
        Array.Fill(data, fill);
        System.IO.File.WriteAllBytes(p, data);
        return p;
    }

    public void Dispose()
    {
        try { Directory.Delete(Root, true); } catch { }
    }
}

public class ScannerAndAnalysisTests
{
    private static Classifier PlainClassifier() => new(RuleSet.LoadDefault(), new KnownFolders());

    [Fact]
    public void Scan_builds_index_with_sizes_paths_and_lookup()
    {
        using var t = new TempTree();
        t.File("a/b/one.txt", 100);
        t.File("a/b/two.mp4", 250);
        t.File("a/three.zip", 50);
        Directory.CreateDirectory(Path.Combine(t.Root, "a", "three"));
        for (var i = 0; i < 300; i++) t.File($"many/f{i}.dat", 10);

        var result = new Scanner(PlainClassifier()).Scan(new ScanOptions { Roots = new[] { t.Root } }, null, CancellationToken.None);
        var idx = result.Index;

        Assert.Equal(303, result.Files);
        Assert.Equal(100 + 250 + 50 + 300 * 10, idx.Size(idx.Roots[0]));
        var two = idx.FindByPath(Path.Combine(t.Root, "a", "b", "two.mp4"));
        Assert.True(two >= 0);
        Assert.Equal(250, idx.Size(two));
        Assert.Equal(FileKind.Video, idx.Kind(two));
        Assert.Equal(Path.Combine(t.Root, "a", "b", "two.mp4"), idx.FullPath(two));
        var b = idx.FindByPath(Path.Combine(t.Root, "A", "B")); // case-insensitive
        Assert.Equal(350, idx.Size(b));
        Assert.Equal(-1, idx.FindByPath(Path.Combine(t.Root, "nope")));
    }

    [Fact]
    public void Scan_does_not_follow_symlinked_directories()
    {
        using var t = new TempTree();
        t.File("real/x.bin", 1000);
        Directory.CreateSymbolicLink(Path.Combine(t.Root, "link"), Path.Combine(t.Root, "real"));
        var r = new Scanner(PlainClassifier()).Scan(new ScanOptions { Roots = new[] { t.Root } }, null, CancellationToken.None);
        Assert.Equal(1000, r.Index.Size(r.Index.Roots[0]));
        var link = r.Index.FindByPath(Path.Combine(t.Root, "link"));
        Assert.True((r.Index.Flags(link) & EntryFlags.ReparsePoint) != 0);
    }

    [Fact]
    public void Scan_can_be_cancelled()
    {
        using var t = new TempTree();
        for (var i = 0; i < 50; i++) t.File($"d{i}/f.txt", 1);
        using var cts = new CancellationTokenSource();
        cts.Cancel();
        Assert.ThrowsAny<OperationCanceledException>(() =>
            new Scanner(PlainClassifier()).Scan(new ScanOptions { Roots = new[] { t.Root } }, null, cts.Token));
    }

    [Fact]
    public void Duplicates_are_found_by_content_not_name_or_size_alone()
    {
        using var t = new TempTree();
        t.File("1/a.bin", 100_000, 7);
        t.File("2/b.bin", 100_000, 7);
        t.File("3/c.bin", 100_000, 7);
        var p = t.File("4/d.bin", 100_000, 7);
        var bytes = File.ReadAllBytes(p);
        bytes[50_000] = 9; // same size, same head/tail, different middle
        File.WriteAllBytes(p, bytes);
        t.File("5/e.bin", 5, 7);

        var r = new Scanner(PlainClassifier()).Scan(new ScanOptions { Roots = new[] { t.Root } }, null, CancellationToken.None);
        var all = Enumerable.Range(0, r.Index.Count).Where(i => !r.Index.IsDirectory(i));
        var groups = DuplicateFinder.Find(r.Index, all, 1, null, CancellationToken.None);
        var g = Assert.Single(groups);
        Assert.Equal(3, g.Files.Count);
        Assert.Equal(200_000, g.WastedBytes);
    }

    [Fact]
    public void Suggestions_find_extracted_archives()
    {
        using var t = new TempTree();
        t.File("dl/game.zip", 1000);
        t.File("dl/game/readme.txt", 10);
        t.File("dl/other.zip", 1000);
        var r = new Scanner(PlainClassifier()).Scan(new ScanOptions { Roots = new[] { t.Root } }, null, CancellationToken.None);
        var s = SuggestionEngine.Build(r.Index, new KnownFolders(), DateTime.UtcNow);
        var ex = Assert.Single(s, x => x.Id == "extracted-archives");
        Assert.Single(ex.Items);
        Assert.Equal("game.zip", r.Index.Name(ex.Items[0]));
    }

    [Fact]
    public void Office_mru_value_is_parsed()
    {
        Assert.True(UsageResolver.TryParseOfficeMru(@"[F00000000][T01D9B3C1A2B3C4D0][O00000000]*C:\Docs\report.docx", out var path, out var ticks));
        Assert.Equal(@"C:\Docs\report.docx", path);
        Assert.Equal(DateTime.FromFileTimeUtc(0x01D9B3C1A2B3C4D0).Ticks, ticks);
    }

    [Fact]
    public void Lnk_parser_reads_unicode_local_base_path()
    {
        const string target = @"C:\Users\an\Tài liệu\báo cáo.docx";
        var lnk = BuildLnk(target);
        Assert.Equal(target, LnkParser.GetTarget(lnk, null));
    }

    [Fact]
    public void Usage_evidence_overrides_last_used()
    {
        using var t = new TempTree();
        var f = t.File("doc.pdf", 10);
        File.SetLastWriteTimeUtc(f, new DateTime(2020, 1, 1, 0, 0, 0, DateTimeKind.Utc));
        File.SetCreationTimeUtc(f, new DateTime(2020, 1, 1, 0, 0, 0, DateTimeKind.Utc));
        var r = new Scanner(PlainClassifier()).Scan(new ScanOptions { Roots = new[] { t.Root } }, null, CancellationToken.None);
        var ev = new UsageEvidence();
        var opened = new DateTime(2025, 6, 1, 0, 0, 0, DateTimeKind.Utc).Ticks;
        ev.Add(f, opened, LastUsedSource.RecentItems);
        Assert.Equal(1, UsageResolver.Apply(r.Index, ev));
        var i = r.Index.FindByPath(f);
        Assert.Equal(opened, r.Index.LastUsedTicks(i));
        Assert.Equal(LastUsedSource.RecentItems, r.Index.UsedSource(i));
    }

    [Fact]
    public void Cleanup_deletes_personal_files_and_refuses_changed_or_blocked_items()
    {
        using var t = new TempTree();
        var keep = t.File("p/changed.txt", 10);
        var del = t.File("p/old.txt", 10);
        var dir = Path.Combine(t.Root, "p", "folder");
        t.File("p/folder/x.txt", 5);
        var exec = new CleanupExecutor(PlainClassifier());
        var items = new List<CleanupItem>
        {
            new() { Path = del, ExpectedSize = 10 },
            new() { Path = keep, ExpectedSize = 999 }, // size differs from the scan
            new() { Path = dir, IsDirectory = true },
            new() { Path = Path.GetPathRoot(t.Root)!, IsDirectory = true }, // drive root
        };
        var r = exec.Execute(items, CleanupMode.Permanent, null, null, CancellationToken.None);
        Assert.Equal(2, r.Succeeded);
        Assert.Equal(2, r.SkippedBySafety);
        Assert.False(File.Exists(del));
        Assert.False(Directory.Exists(dir));
        Assert.True(File.Exists(keep));
    }

    [Fact]
    public void Quarantine_moves_and_restores()
    {
        using var t = new TempTree();
        using var q = new TempTree();
        var f = t.File("p/big.iso", 1234);
        var exec = new CleanupExecutor(PlainClassifier());
        var r = exec.Execute(new List<CleanupItem> { new() { Path = f, ExpectedSize = 1234 } }, CleanupMode.QuarantineToOtherDrive, q.Root, null, CancellationToken.None);
        Assert.Equal(1, r.Succeeded);
        Assert.False(File.Exists(f));
        Assert.NotNull(r.QuarantineFolder);
        var (ok, fail) = CleanupExecutor.RestoreQuarantine(r.QuarantineFolder!);
        Assert.Equal((1, 0), (ok, fail));
        Assert.True(File.Exists(f));
    }

    [Fact]
    public void Junk_groups_respect_minimum_age()
    {
        var kf = new KnownFolders { Temp = "/fake/temp", SystemDrive = "", WindowsDir = "" };
        var c = new Classifier(RuleSet.LoadDefault(), kf, null, '/');
        var idx = new FileIndex();
        var now = DateTime.UtcNow;
        var root = idx.Add(-1, "/fake", EntryFlags.Directory, 0, 0, 0, 0, Category.Personal, -1, FileKind.Other);
        var ctx = c.ClassifyDirectory("/fake/temp", "temp", c.ClassifyRoot("/fake"), false);
        Assert.Equal(Category.SystemJunk, ctx.Category);
        var tmp = idx.Add(root, "temp", EntryFlags.Directory, 0, 0, 0, 0, ctx.Category, ctx.RuleId, FileKind.Other);
        idx.Add(tmp, "old.tmp", EntryFlags.None, 100, now.AddDays(-3).Ticks, now.AddDays(-3).Ticks, 0, Category.SystemJunk, ctx.RuleId, FileKind.System);
        idx.Add(tmp, "new.tmp", EntryFlags.None, 50, now.AddHours(-1).Ticks, now.AddHours(-1).Ticks, 0, Category.SystemJunk, ctx.RuleId, FileKind.System);
        idx.Complete();
        var g = Assert.Single(Reports.JunkGroups(idx, c.JunkRules, now));
        Assert.Equal(100, g.Bytes);
        Assert.Equal(50, g.SkippedYoungBytes);
    }

    /// <summary>Builds a minimal .lnk with LinkInfo (header 0x24 + LocalBasePathUnicode).</summary>
    private static byte[] BuildLnk(string target)
    {
        var header = new byte[0x4C];
        BinaryPrimitives.WriteUInt32LittleEndian(header, 0x4C);
        BinaryPrimitives.WriteUInt32LittleEndian(header.AsSpan(0x14), 0x2 | 0x80); // HasLinkInfo | IsUnicode

        var ansi = Encoding.ASCII.GetBytes("C:\\x\0");
        var uni = Encoding.Unicode.GetBytes(target + "\0");
        var suffixAnsi = new byte[] { 0 };
        var suffixUni = new byte[] { 0, 0 };
        const int liHeader = 0x24;
        var ansiOff = liHeader;
        var suffixOff = ansiOff + ansi.Length;
        var uniOff = suffixOff + suffixAnsi.Length;
        var suffixUniOff = uniOff + uni.Length;
        var size = suffixUniOff + suffixUni.Length;
        var li = new byte[size];
        BinaryPrimitives.WriteUInt32LittleEndian(li, (uint)size);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(4), liHeader);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(8), 1);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(0x0C), 0);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(0x10), (uint)ansiOff);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(0x14), 0);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(0x18), (uint)suffixOff);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(0x1C), (uint)uniOff);
        BinaryPrimitives.WriteUInt32LittleEndian(li.AsSpan(0x20), (uint)suffixUniOff);
        ansi.CopyTo(li, ansiOff);
        suffixAnsi.CopyTo(li, suffixOff);
        uni.CopyTo(li, uniOff);
        suffixUni.CopyTo(li, suffixUniOff);
        return header.Concat(li).ToArray();
    }
}
