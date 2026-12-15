namespace SmartCleaner.Core.Cleanup;

/// <summary>Records every action (delete/move/run command) so the user can review it later.</summary>
public static class AuditLog
{
    private static readonly object Gate = new();

    public static string Directory
    {
        get
        {
            var baseDir = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            if (string.IsNullOrEmpty(baseDir)) baseDir = Path.GetTempPath();
            return Path.Combine(baseDir, "SmartCleaner", "logs");
        }
    }

    public static string TodayFile => Path.Combine(Directory, $"audit-{DateTime.Now:yyyyMMdd}.log");

    public static event Action<string>? LineWritten;

    public static void Write(string message)
    {
        var line = $"{DateTime.Now:yyyy-MM-dd HH:mm:ss}  {message}";
        lock (Gate)
        {
            try
            {
                System.IO.Directory.CreateDirectory(Directory);
                File.AppendAllText(TodayFile, line + Environment.NewLine);
            }
            catch
            {
                // Drive full / no write permission: never let logging break the main flow.
            }
        }
        LineWritten?.Invoke(line);
    }

    public static string ReadToday()
    {
        try { return File.Exists(TodayFile) ? File.ReadAllText(TodayFile) : ""; }
        catch { return ""; }
    }
}
