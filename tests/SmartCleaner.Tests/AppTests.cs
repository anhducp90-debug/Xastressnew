using SmartCleaner.Core.Apps;
using Xunit;

namespace SmartCleaner.Tests;

public class AppTests
{
    private static InstalledApp Win32(string name, string publisher = "", string? uninstall = @"""C:\Program Files\X\uninst.exe""",
        bool systemComponent = false, bool noRemove = false, string? parent = null, string? releaseType = null, string? productCode = null) => new()
    {
        Id = name, Name = name, Publisher = publisher, Source = AppSource.Win32Machine, UninstallString = uninstall,
        SystemComponent = systemComponent, NoRemove = noRemove, ParentKeyName = parent, ReleaseType = releaseType, ProductCode = productCode,
    };

    private static InstalledApp Store(string package, bool framework = false, bool nonRemovable = false, string sig = "Store") => new()
    {
        Id = package, Name = package, PackageName = package, PackageFullName = package + "_1.0.0.0_x64__8wekyb3d8bbwe",
        Source = AppSource.Store, IsFramework = framework, NonRemovable = nonRemovable, SignatureKind = sig,
    };

    private static AppCategory Cat(InstalledApp a)
    {
        AppClassifier.Classify(a);
        return a.Category;
    }

    [Theory]
    [InlineData("Microsoft Visual C++ 2015-2022 Redistributable (x64) - 14.38.33130", AppCategory.System)]
    [InlineData("Microsoft .NET Runtime - 8.0.1 (x64)", AppCategory.System)]
    [InlineData("Microsoft Windows Desktop Runtime - 8.0.1 (x64)", AppCategory.System)]
    [InlineData("Microsoft Edge WebView2 Runtime", AppCategory.System)]
    [InlineData("Security Update for Microsoft Office (KB5002469)", AppCategory.System)]
    [InlineData("McAfee LiveSafe", AppCategory.Bloatware)]
    [InlineData("WildTangent Games App", AppCategory.Bloatware)]
    [InlineData("Driver Booster 11", AppCategory.Bloatware)]
    [InlineData("Wave Browser", AppCategory.Bloatware)]
    [InlineData("Realtek High Definition Audio Driver", AppCategory.Caution)]
    [InlineData("NVIDIA Graphics Driver 546.33", AppCategory.Caution)]
    [InlineData("Intel(R) Management Engine Components", AppCategory.Caution)]
    [InlineData("Kaspersky Plus", AppCategory.Caution)]
    [InlineData("Python 3.12.1 (64-bit)", AppCategory.Caution)]
    [InlineData("VLC media player", AppCategory.Removable)]
    [InlineData("Zalo", AppCategory.Removable)]
    [InlineData("Steam", AppCategory.Removable)]
    [InlineData("Unikey 4.3", AppCategory.Removable)]
    public void Win32_apps_are_classified_by_name(string name, AppCategory expected) => Assert.Equal(expected, Cat(Win32(name)));

    [Fact]
    public void Windows_flags_make_apps_system()
    {
        Assert.Equal(AppCategory.System, Cat(Win32("Some Component", systemComponent: true)));
        Assert.Equal(AppCategory.System, Cat(Win32("Locked App", noRemove: true)));
        Assert.Equal(AppCategory.System, Cat(Win32("Update for X", parent: "{GUID}")));
        Assert.Equal(AppCategory.System, Cat(Win32("Hotfix", releaseType: "Hotfix")));
        Assert.Equal(AppCategory.System, Cat(Win32("No uninstaller", uninstall: null)));
        // A bloatware app flagged by Windows as a system component is still NOT uninstallable.
        Assert.Equal(AppCategory.System, Cat(Win32("McAfee Core", systemComponent: true)));
    }

    [Theory]
    [InlineData("Microsoft.VCLibs.140.00", true, false, "Store", AppCategory.System)]
    [InlineData("Microsoft.WindowsStore", false, false, "Store", AppCategory.System)]
    [InlineData("Microsoft.DesktopAppInstaller", false, false, "Store", AppCategory.System)]
    [InlineData("Microsoft.SecHealthUI", false, false, "Store", AppCategory.System)]
    [InlineData("Microsoft.Windows.ShellExperienceHost", false, false, "System", AppCategory.System)]
    [InlineData("SomeVendor.App", false, true, "Store", AppCategory.System)]
    [InlineData("king.com.CandyCrushSaga", false, false, "Store", AppCategory.Bloatware)]
    [InlineData("Microsoft.BingWeather", false, false, "Store", AppCategory.Bloatware)]
    [InlineData("Microsoft.MicrosoftSolitaireCollection", false, false, "Store", AppCategory.Bloatware)]
    [InlineData("Clipchamp.Clipchamp", false, false, "Store", AppCategory.Bloatware)]
    [InlineData("Microsoft.HEIFImageExtension", false, false, "Store", AppCategory.Caution)]
    [InlineData("Microsoft.WindowsCalculator", false, false, "Store", AppCategory.Caution)]
    [InlineData("RealtekSemiconductorCorp.RealtekAudioControl", false, false, "Store", AppCategory.Caution)]
    [InlineData("Microsoft.Todos", false, false, "Store", AppCategory.Removable)]
    [InlineData("5319275A.WhatsAppDesktop", false, false, "Store", AppCategory.Removable)]
    public void Store_apps_are_classified(string pkg, bool framework, bool nonRemovable, string sig, AppCategory expected) =>
        Assert.Equal(expected, Cat(Store(pkg, framework, nonRemovable, sig)));

    [Fact]
    public void System_apps_cannot_be_uninstalled()
    {
        var a = Win32("Microsoft Visual C++ 2019 Redistributable");
        AppClassifier.Classify(a);
        Assert.False(a.CanUninstall);
        var b = Win32("VLC media player");
        AppClassifier.Classify(b);
        Assert.True(b.CanUninstall);
    }

    [Fact]
    public void Uninstall_commands_are_built_for_common_installers()
    {
        var msi = AppUninstaller.BuildCommand(Win32("A", uninstall: "MsiExec.exe /I{11111111-2222-3333-4444-555555555555}"), true)!;
        Assert.Equal("msiexec.exe", msi.FileName);
        Assert.Equal("/x {11111111-2222-3333-4444-555555555555} /qb- /norestart", msi.Arguments);

        var msiByCode = AppUninstaller.BuildCommand(Win32("A", productCode: "{AAAAAAAA-2222-3333-4444-555555555555}"), false)!;
        Assert.Equal("/x {AAAAAAAA-2222-3333-4444-555555555555} /norestart", msiByCode.Arguments);

        var inno = AppUninstaller.BuildCommand(Win32("B", uninstall: @"""C:\Program Files\B\unins000.exe"""), true)!;
        Assert.Equal(@"C:\Program Files\B\unins000.exe", inno.FileName);
        Assert.Equal("/VERYSILENT /SUPPRESSMSGBOXES /NORESTART", inno.Arguments);
        Assert.Equal("Inno Setup", inno.Kind);

        var nsis = AppUninstaller.BuildCommand(Win32("C", uninstall: @"C:\Program Files (x86)\C App\uninst.exe"), true)!;
        Assert.Equal(@"C:\Program Files (x86)\C App\uninst.exe", nsis.FileName);
        Assert.Equal("/S", nsis.Arguments);

        var other = AppUninstaller.BuildCommand(Win32("D", uninstall: @"""C:\Program Files\D\setup.exe"" -remove -lang en"), true)!;
        Assert.False(other.IsSilent);
        Assert.Equal("-remove -lang en", other.Arguments);

        var quiet = AppUninstaller.BuildCommand(new InstalledApp
        {
            Id = "E", Name = "E", Source = AppSource.Win32User, UninstallString = @"""C:\E\Update.exe"" --uninstall",
            QuietUninstallString = @"""C:\E\Update.exe"" --uninstall -s",
        }, true)!;
        Assert.True(quiet.IsSilent);
        Assert.Equal("--uninstall -s", quiet.Arguments);

        Assert.Null(AppUninstaller.BuildCommand(Store("x.y"), true));
    }
}
