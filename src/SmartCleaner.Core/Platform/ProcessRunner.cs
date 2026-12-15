using System.Diagnostics;
using System.Globalization;
using System.Security.Principal;
using System.Text;

namespace SmartCleaner.Core.Platform;

public sealed record ProcessResult(int ExitCode, string Output);

/// <summary>Runs system commands (DISM, powercfg, vssadmin, cleanmgr...) hidden, streaming their output to the UI.</summary>
public static class ProcessRunner
{
    private static Encoding OemEncoding
    {
        get
        {
            try
            {
                Encoding.RegisterProvider(CodePagesEncodingProvider.Instance);
                return Encoding.GetEncoding(CultureInfo.CurrentCulture.TextInfo.OEMCodePage);
            }
            catch
            {
                return Encoding.UTF8;
            }
        }
    }

    public static async Task<ProcessResult> RunAsync(string fileName, string arguments, IProgress<string>? output,
        CancellationToken ct, Encoding? encoding = null, string? stdin = null)
    {
        var psi = new ProcessStartInfo(fileName, arguments)
        {
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            RedirectStandardInput = stdin != null,
            StandardOutputEncoding = encoding ?? OemEncoding,
            StandardErrorEncoding = encoding ?? OemEncoding,
        };
        output?.Report($"> {fileName} {arguments}");
        var sb = new StringBuilder();
        using var p = new Process { StartInfo = psi, EnableRaisingEvents = true };
        p.OutputDataReceived += (_, e) =>
        {
            if (e.Data == null) return;
            lock (sb) sb.AppendLine(e.Data);
            if (!string.IsNullOrWhiteSpace(e.Data)) output?.Report(e.Data);
        };
        p.ErrorDataReceived += (_, e) =>
        {
            if (e.Data == null) return;
            lock (sb) sb.AppendLine(e.Data);
            if (!string.IsNullOrWhiteSpace(e.Data)) output?.Report(e.Data);
        };
        p.Start();
        p.BeginOutputReadLine();
        p.BeginErrorReadLine();
        if (stdin != null)
        {
            await p.StandardInput.WriteAsync(stdin);
            p.StandardInput.Close();
        }
        try
        {
            await p.WaitForExitAsync(ct);
        }
        catch (OperationCanceledException)
        {
            try { p.Kill(true); } catch { }
            throw;
        }
        output?.Report($"(mã thoát: {p.ExitCode})");
        return new ProcessResult(p.ExitCode, sb.ToString());
    }

    /// <summary>Runs a PowerShell command and returns stdout (trimmed).</summary>
    public static async Task<string?> PowerShellAsync(string command, CancellationToken ct)
    {
        try
        {
            var r = await RunAsync("powershell.exe",
                "-NoProfile -NonInteractive -ExecutionPolicy Bypass -Command \"" + command.Replace("\"", "\\\"") + "\"",
                null, ct, Encoding.UTF8);
            return r.ExitCode == 0 ? r.Output.Trim() : null;
        }
        catch (OperationCanceledException) { throw; }
        catch { return null; }
    }

    public static string SystemTool(string exe)
    {
        var sys = Environment.GetFolderPath(Environment.SpecialFolder.System);
        var p = Path.Combine(sys, exe);
        return File.Exists(p) ? p : exe;
    }
}

public static class Elevation
{
    public static bool IsAdministrator
    {
        get
        {
            if (!OperatingSystem.IsWindows()) return false;
            try
            {
                using var id = WindowsIdentity.GetCurrent();
                return new WindowsPrincipal(id).IsInRole(WindowsBuiltInRole.Administrator);
            }
            catch { return false; }
        }
    }

    /// <summary>Restarts the current app with Administrator rights (UAC). Returns false if the user declines.</summary>
    public static bool RestartAsAdministrator(string? arguments = null)
    {
        try
        {
            var exe = Environment.ProcessPath;
            if (exe == null) return false;
            Process.Start(new ProcessStartInfo(exe, arguments ?? "") { UseShellExecute = true, Verb = "runas" });
            return true;
        }
        catch
        {
            return false;
        }
    }
}
