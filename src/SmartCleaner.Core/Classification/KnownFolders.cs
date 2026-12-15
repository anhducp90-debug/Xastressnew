using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Classification;

/// <summary>Important system paths, used to expand the {TOKEN} placeholders in the rules.</summary>
public sealed class KnownFolders
{
    public string WindowsDir { get; init; } = "";
    public string SystemDrive { get; init; } = "";
    public string ProgramFiles { get; init; } = "";
    public string ProgramFilesX86 { get; init; } = "";
    public string ProgramData { get; init; } = "";
    public string UsersRoot { get; init; } = "";
    public string UserProfile { get; init; } = "";
    public string LocalAppData { get; init; } = "";
    public string RoamingAppData { get; init; } = "";
    public string Temp { get; init; } = "";
    public string Downloads { get; init; } = "";

    public IReadOnlyDictionary<string, string> Tokens => new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase)
    {
        ["WINDIR"] = WindowsDir,
        ["SYSTEMDRIVE"] = SystemDrive,
        ["PROGRAMFILES"] = ProgramFiles,
        ["PROGRAMFILESX86"] = ProgramFilesX86,
        ["PROGRAMDATA"] = ProgramData,
        ["USERSROOT"] = UsersRoot,
        ["USERPROFILE"] = UserProfile,
        ["LOCALAPPDATA"] = LocalAppData,
        ["APPDATA"] = RoamingAppData,
        ["TEMP"] = Temp,
        ["DOWNLOADS"] = Downloads,
    };

    public static KnownFolders FromEnvironment()
    {
        static string Trim(string? p) => string.IsNullOrWhiteSpace(p) ? "" : p.TrimEnd('\\', '/');

        var windows = Trim(Environment.GetFolderPath(Environment.SpecialFolder.Windows));
        var systemDrive = Trim(Environment.GetEnvironmentVariable("SystemDrive"));
        if (systemDrive.Length == 0 && windows.Length >= 2) systemDrive = windows[..2];
        var profile = Trim(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile));
        var downloads = Trim(NativeMethods.TryGetDownloadsFolder());
        if (downloads.Length == 0 && profile.Length > 0) downloads = Path.Combine(profile, "Downloads");

        return new KnownFolders
        {
            WindowsDir = windows,
            SystemDrive = systemDrive,
            ProgramFiles = Trim(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles)),
            ProgramFilesX86 = Trim(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86)),
            ProgramData = Trim(Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData)),
            UsersRoot = profile.Length > 0 ? Trim(Path.GetDirectoryName(profile)) : "",
            UserProfile = profile,
            LocalAppData = Trim(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData)),
            RoamingAppData = Trim(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData)),
            Temp = Trim(Path.GetTempPath()),
            Downloads = downloads,
        };
    }
}
