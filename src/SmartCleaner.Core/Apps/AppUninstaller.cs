using System.Diagnostics;
using System.Text.RegularExpressions;
using Microsoft.Win32;
using SmartCleaner.Core.Cleanup;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Apps;

public sealed record UninstallCommand(string FileName, string Arguments, bool IsSilent, string Kind);

public sealed class UninstallResult
{
    public bool Success { get; set; }
    public string Message { get; set; } = "";
    /// <summary>Leftover folders after uninstalling (the user confirms before they are deleted).</summary>
    public List<string> Leftovers { get; } = new();
}

/// <summary>
/// Uninstalls apps: MSI (msiexec /x), Inno Setup, NSIS, InstallShield…, Store (Remove-AppxPackage).
/// Prefers silent uninstall when the installer type is recognized; otherwise opens the vendor's uninstaller.
/// After uninstalling, looks for leftover folders (InstallLocation, AppData/ProgramData folders with the same name).
/// </summary>
public static class AppUninstaller
{
    private static readonly Regex ExeRx = new(@"^\s*""?(?<exe>[^""]+?\.exe)""?\s*(?<args>.*)$", RegexOptions.IgnoreCase);

    /// <summary>Builds the uninstall command (pure function, testable).</summary>
    public static UninstallCommand? BuildCommand(InstalledApp app, bool preferSilent)
    {
        if (app.Source == AppSource.Store) return null;

        if (app.ProductCode != null)
            return new UninstallCommand("msiexec.exe", $"/x {app.ProductCode} {(preferSilent ? "/qb- /norestart" : "/norestart")}", preferSilent, "MSI");

        if (preferSilent && !string.IsNullOrWhiteSpace(app.QuietUninstallString) && Split(app.QuietUninstallString!) is { } q)
            return new UninstallCommand(q.Exe, q.Args, true, "Quiet");

        if (string.IsNullOrWhiteSpace(app.UninstallString)) return null;
        var s = app.UninstallString!;

        var msi = Regex.Match(s, @"msiexec(\.exe)?\s.*?/[IX]\s*(?<g>\{[0-9A-F\-]+\})", RegexOptions.IgnoreCase);
        if (msi.Success)
            return new UninstallCommand("msiexec.exe", $"/x {msi.Groups["g"].Value} {(preferSilent ? "/qb- /norestart" : "/norestart")}", preferSilent, "MSI");

        var parts = Split(s);
        if (parts == null) return new UninstallCommand("cmd.exe", "/c " + s, false, "Command");
        var (exe, args) = parts.Value;
        var file = exe[(exe.LastIndexOfAny(new[] { '\\', '/' }) + 1)..];

        if (preferSilent)
        {
            // Inno Setup: unins000.exe
            if (Regex.IsMatch(file, @"^unins\d{3}\.exe$", RegexOptions.IgnoreCase))
                return new UninstallCommand(exe, AddArgs(args, "/VERYSILENT /SUPPRESSMSGBOXES /NORESTART"), true, "Inno Setup");
            // NSIS: uninst.exe / Uninstall.exe / uninstaller.exe (most support /S)
            if (Regex.IsMatch(file, @"^(uninst|uninstall|uninstaller|Uninstall .+)\.exe$", RegexOptions.IgnoreCase) && !args.Contains("/S", StringComparison.Ordinal))
                return new UninstallCommand(exe, AddArgs(args, "/S"), true, "NSIS");
        }
        return new UninstallCommand(exe, args, false, "Interactive");
    }

    private static string AddArgs(string args, string extra) => string.IsNullOrWhiteSpace(args) ? extra : args.Trim() + " " + extra;

    /// <summary>Splits "exe" + arguments, also handling unquoted paths that contain spaces (C:\Program Files\X\uninst.exe /x).</summary>
    public static (string Exe, string Args)? Split(string command)
    {
        var m = ExeRx.Match(command);
        if (!m.Success) return null;
        return (Environment.ExpandEnvironmentVariables(m.Groups["exe"].Value.Trim()), m.Groups["args"].Value.Trim());
    }

    public static async Task<UninstallResult> UninstallAsync(InstalledApp app, bool preferSilent, bool deprovisionStore,
        IProgress<string> log, CancellationToken ct)
    {
        var result = new UninstallResult();
        if (app.Category == AppCategory.System)
        {
            result.Message = "Ứng dụng hệ thống – không được phép gỡ.";
            return result;
        }
        AuditLog.Write($"GỠ ỨNG DỤNG  {app.Name} {app.Version} ({app.Source})");

        if (app.Source == AppSource.Store)
        {
            var allUsers = Elevation.IsAdministrator ? " -AllUsers" : "";
            var cmd = $"Remove-AppxPackage -Package '{app.PackageFullName!.Replace("'", "''")}'{allUsers} -ErrorAction Stop";
            if (deprovisionStore && Elevation.IsAdministrator && app.PackageName != null)
                cmd += $"; Get-AppxProvisionedPackage -Online | Where-Object DisplayName -eq '{app.PackageName.Replace("'", "''")}' | Remove-AppxProvisionedPackage -Online -ErrorAction SilentlyContinue | Out-Null";
            var r = await ProcessRunner.RunAsync("powershell.exe",
                $"-NoProfile -NonInteractive -ExecutionPolicy Bypass -Command \"{cmd.Replace("\"", "\\\"")}\"", log, ct, System.Text.Encoding.UTF8);
            result.Success = r.ExitCode == 0;
            result.Message = result.Success ? "Đã gỡ." : "Gỡ thất bại: " + LastLine(r.Output);
        }
        else
        {
            var command = BuildCommand(app, preferSilent);
            if (command == null)
            {
                result.Message = "Không tìm thấy lệnh gỡ cài đặt.";
                return result;
            }
            log.Report($"Kiểu trình gỡ: {command.Kind}{(command.IsSilent ? " (im lặng)" : " – hãy làm theo cửa sổ gỡ cài đặt")}");
            ProcessResult r;
            try
            {
                if (command.IsSilent || command.Kind == "MSI")
                    r = await ProcessRunner.RunAsync(ResolveTool(command.FileName), command.Arguments, log, ct);
                else
                    r = await RunVisibleAsync(command.FileName, command.Arguments, ct);
            }
            catch (Exception ex) when (ex is not OperationCanceledException)
            {
                result.Message = "Không chạy được trình gỡ: " + ex.Message;
                return result;
            }

            // Many uninstallers (Inno, InstallShield) copy themselves to %TEMP% and exit immediately => wait for the registry key to disappear.
            log.Report("Đang chờ trình gỡ hoàn tất...");
            var gone = await WaitForRegistryKeyGoneAsync(app, TimeSpan.FromMinutes(command.IsSilent ? 5 : 15), ct);
            // msiexec: 0 = OK, 3010 = OK + restart needed, 1605 = already uninstalled
            result.Success = gone || r.ExitCode is 0 or 3010 or 1605 && !StillInstalled(app);
            result.Message = result.Success
                ? (r.ExitCode == 3010 ? "Đã gỡ – cần khởi động lại máy." : "Đã gỡ.")
                : r.ExitCode == 1602 ? "Người dùng đã huỷ." : $"Trình gỡ kết thúc (mã {r.ExitCode}) nhưng ứng dụng vẫn còn.";
        }

        if (result.Success) FindLeftovers(app, result.Leftovers);
        AuditLog.Write($"GỠ ỨNG DỤNG  {app.Name}: {result.Message}");
        return result;
    }

    private static string ResolveTool(string exe) => Path.IsPathRooted(exe) ? exe : ProcessRunner.SystemTool(exe);

    private static async Task<ProcessResult> RunVisibleAsync(string exe, string args, CancellationToken ct)
    {
        using var p = Process.Start(new ProcessStartInfo(exe, args) { UseShellExecute = true })
                      ?? throw new InvalidOperationException("Không khởi động được trình gỡ.");
        await p.WaitForExitAsync(ct);
        return new ProcessResult(p.ExitCode, "");
    }

    private static string LastLine(string s) =>
        s.Split('\n', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).LastOrDefault() ?? "";

    public static bool StillInstalled(InstalledApp app)
    {
        if (!OperatingSystem.IsWindows() || app.RegistryKeyPath == null) return false;
        var parts = app.RegistryKeyPath.Split('|');
        var hive = parts[0].StartsWith("HKLM", StringComparison.Ordinal) ? RegistryHive.LocalMachine : RegistryHive.CurrentUser;
        var view = parts.Length > 1 && Enum.TryParse<RegistryView>(parts[1], out var v) ? v : RegistryView.Default;
        var sub = parts[0][5..];
        try
        {
            using var k = RegistryKey.OpenBaseKey(hive, view).OpenSubKey(sub);
            return k != null;
        }
        catch { return false; }
    }

    private static async Task<bool> WaitForRegistryKeyGoneAsync(InstalledApp app, TimeSpan timeout, CancellationToken ct)
    {
        var sw = Stopwatch.StartNew();
        while (sw.Elapsed < timeout)
        {
            if (!StillInstalled(app)) return true;
            await Task.Delay(2000, ct);
        }
        return !StillInstalled(app);
    }

    /// <summary>Finds leftover folders: InstallLocation and AppData/ProgramData folders whose name exactly matches the app/publisher name.</summary>
    public static void FindLeftovers(InstalledApp app, List<string> output)
    {
        void Consider(string? p)
        {
            if (string.IsNullOrEmpty(p)) return;
            try
            {
                if (Directory.Exists(p) && !output.Contains(p, StringComparer.OrdinalIgnoreCase)) output.Add(p);
            }
            catch { }
        }

        if (app.InstallLocation != null && app.InstallLocation.Length > 3) Consider(app.InstallLocation);
        var names = new List<string> { app.Name };
        // "Contoso App 2.1" -> also try "Contoso App"
        var noVersion = Regex.Replace(app.Name, @"\s+v?\d+(\.\d+)*.*$", "").Trim();
        if (noVersion.Length >= 3 && noVersion != app.Name) names.Add(noVersion);
        var roots = new[]
        {
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData),
        };
        foreach (var root in roots.Where(r => r.Length > 0))
        {
            foreach (var n in names)
            {
                if (n.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0) continue;
                Consider(Path.Combine(root, n));
                if (app.Publisher.Length >= 2 && app.Publisher.IndexOfAny(Path.GetInvalidFileNameChars()) < 0)
                    Consider(Path.Combine(root, app.Publisher, n));
            }
        }
        if (app.Source == AppSource.Store && app.PackageName != null)
        {
            // Data of an uninstalled Store app: %LOCALAPPDATA%\Packages\<PackageFamilyName> (name_publisherId)
            var pkgRoot = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Packages");
            try
            {
                foreach (var d in Directory.EnumerateDirectories(pkgRoot, app.PackageName + "_*")) Consider(d);
            }
            catch { }
        }
    }
}
