using System.IO;
using System.Text.Json;

namespace SmartCleaner.App;

public sealed class AppSettings
{
    public List<string> Exclusions { get; set; } = new();
    public bool LowPriority { get; set; }
    public bool UseMft { get; set; } = true;
    public int DeleteMode { get; set; } = 0; // 0 = quarantine, 1 = permanent, 2 = recycle bin
    public string? TargetDrive { get; set; }

    private static string FilePath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "SmartCleaner", "settings.json");

    public static AppSettings Load()
    {
        try
        {
            if (File.Exists(FilePath)) return JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(FilePath)) ?? new AppSettings();
        }
        catch { }
        return new AppSettings();
    }

    public void Save()
    {
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(FilePath)!);
            File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
        }
        catch { }
    }
}
