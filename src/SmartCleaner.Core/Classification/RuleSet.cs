using System.Reflection;
using System.Text.Json;
using System.Text.Json.Serialization;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Classification;

public sealed class RootRule
{
    public string Path { get; set; } = "";
    [JsonConverter(typeof(JsonStringEnumConverter))]
    public Category Category { get; set; }
}

public sealed class JunkRule
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string Group { get; set; } = "";
    public string Description { get; set; } = "";
    [JsonConverter(typeof(JsonStringEnumConverter))]
    public RiskLevel Risk { get; set; }
    public bool DefaultChecked { get; set; }
    public List<string> Paths { get; set; } = new();
    public List<string> Files { get; set; } = new();
    public List<string> FilePatterns { get; set; } = new();
    public double MinAgeHours { get; set; }
}

/// <summary>Classification rule set (JSON). Can be overridden by a rules.json file next to the exe.</summary>
public sealed class RuleSet
{
    public int Version { get; set; }
    public List<RootRule> Roots { get; set; } = new();
    public List<string> ProtectedFileNamesAtDriveRoot { get; set; } = new();
    public List<string> SkipDirNamesAtDriveRoot { get; set; } = new();
    public List<string> ApplicationDirNames { get; set; } = new();
    public List<JunkRule> Junk { get; set; } = new();

    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        PropertyNameCaseInsensitive = true,
        ReadCommentHandling = JsonCommentHandling.Skip,
        AllowTrailingCommas = true,
    };

    public static RuleSet LoadDefault()
    {
        using var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("SmartCleaner.DefaultRules.json")
            ?? throw new InvalidOperationException("Embedded rules not found.");
        return JsonSerializer.Deserialize<RuleSet>(stream, JsonOptions) ?? throw new InvalidOperationException("Invalid rules.");
    }

    public static RuleSet Parse(string json) =>
        JsonSerializer.Deserialize<RuleSet>(json, JsonOptions) ?? throw new InvalidOperationException("Invalid rules.");

    /// <summary>Loads rules.json next to the exe if present (lets advanced users customize), otherwise the embedded rules.</summary>
    public static RuleSet LoadEffective()
    {
        try
        {
            var path = System.IO.Path.Combine(AppContext.BaseDirectory, "rules.json");
            if (File.Exists(path)) return Parse(File.ReadAllText(path));
        }
        catch
        {
            // Invalid file => fall back to the defaults.
        }
        return LoadDefault();
    }
}
