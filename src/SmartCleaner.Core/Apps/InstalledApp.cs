namespace SmartCleaner.Core.Apps;

public enum AppSource : byte
{
    Win32Machine,
    Win32MachineX86,
    Win32User,
    Store,
}

/// <summary>Uninstall classification.</summary>
public enum AppCategory : byte
{
    /// <summary>Junk app / bloatware / ad software: recommended to uninstall.</summary>
    Bloatware = 0,
    /// <summary>User-installed app: can be uninstalled freely.</summary>
    Removable = 1,
    /// <summary>Driver, security software, runtime/codec many apps depend on: only uninstall if you know what you are doing.</summary>
    Caution = 2,
    /// <summary>Windows component, update, framework, protected package: NOT allowed to uninstall.</summary>
    System = 3,
}

public sealed class InstalledApp
{
    public required string Id { get; init; }
    public required string Name { get; set; }
    public string Publisher { get; set; } = "";
    public string Version { get; set; } = "";
    public AppSource Source { get; init; }
    public string? InstallLocation { get; set; }
    public string? UninstallString { get; set; }
    public string? QuietUninstallString { get; set; }
    public string? ProductCode { get; set; }
    public string? DisplayIcon { get; set; }
    public string? RegistryKeyPath { get; set; }
    public long EstimatedSizeBytes { get; set; }
    public DateTime? InstallDate { get; set; }
    public bool SystemComponent { get; set; }
    public bool NoRemove { get; set; }
    public string? ReleaseType { get; set; }
    public string? ParentKeyName { get; set; }

    // Store (MSIX/AppX)
    public string? PackageFullName { get; set; }
    public string? PackageName { get; set; }
    public bool IsFramework { get; set; }
    public bool NonRemovable { get; set; }
    public string? SignatureKind { get; set; }

    // Analysis results
    public AppCategory Category { get; set; } = AppCategory.Removable;
    public string Reason { get; set; } = "";
    public DateTime? LastUsedUtc { get; set; }
    public string LastUsedSource { get; set; } = "";
    public long SizeBytes { get; set; }

    public bool CanUninstall => Category != AppCategory.System &&
                                (Source == AppSource.Store ? !string.IsNullOrEmpty(PackageFullName)
                                                           : !string.IsNullOrEmpty(UninstallString) || !string.IsNullOrEmpty(QuietUninstallString) || ProductCode != null);
}
