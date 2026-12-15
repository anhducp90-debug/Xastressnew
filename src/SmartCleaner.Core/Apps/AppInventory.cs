using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Xml.Linq;
using Microsoft.Win32;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Apps;

/// <summary>
/// Collects the list of installed apps: Win32 (3 Uninstall registry branches: 64-bit, 32-bit, per-user)
/// and Store/MSIX (Get-AppxPackage). Computes the real size (from the scan index when available) and
/// the last time it was run (Prefetch).
/// </summary>
public static class AppInventory
{
#pragma warning disable CA1416 // enum values only; every registry access is guarded by OperatingSystem.IsWindows()
    private static readonly (RegistryHive Hive, RegistryView View, string Path, AppSource Source)[] UninstallKeys =
    {
        (RegistryHive.LocalMachine, RegistryView.Registry64, @"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall", AppSource.Win32Machine),
        (RegistryHive.LocalMachine, RegistryView.Registry32, @"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall", AppSource.Win32MachineX86),
        (RegistryHive.CurrentUser, RegistryView.Default, @"Software\Microsoft\Windows\CurrentVersion\Uninstall", AppSource.Win32User),
    };
#pragma warning restore CA1416

    private static readonly Regex GuidRx = new(@"\{[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}\}", RegexOptions.IgnoreCase);

    public static async Task<List<InstalledApp>> LoadAsync(FileIndex? index, bool includeStore, CancellationToken ct)
    {
        var apps = new List<InstalledApp>();
        if (!OperatingSystem.IsWindows()) return apps;
        await Task.Run(() => apps.AddRange(LoadWin32()), ct);
        if (includeStore) apps.AddRange(await LoadStoreAsync(ct));

        var prefetch = await Task.Run(LoadPrefetch, ct);
        await Task.Run(() =>
        {
            foreach (var a in apps)
            {
                AppClassifier.Classify(a);
                ComputeSizeAndUsage(a, index, prefetch);
            }
        }, ct);
        return apps.OrderBy(a => a.Category).ThenByDescending(a => a.SizeBytes).ToList();
    }

    private static IEnumerable<InstalledApp> LoadWin32()
    {
        if (!OperatingSystem.IsWindows()) yield break;
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var (hive, view, path, source) in UninstallKeys)
        {
            RegistryKey? root = null;
            try
            {
                root = RegistryKey.OpenBaseKey(hive, view).OpenSubKey(path);
            }
            catch { }
            if (root == null) continue;
            using (root)
            {
                foreach (var keyName in root.GetSubKeyNames())
                {
                    InstalledApp? app = null;
                    try
                    {
                        using var k = root.OpenSubKey(keyName);
                        if (k == null) continue;
                        var name = (k.GetValue("DisplayName") as string)?.Trim();
                        if (string.IsNullOrEmpty(name)) continue;
                        var version = k.GetValue("DisplayVersion") as string ?? "";
                        // The same product can appear in several branches (64/32/user): keep the first one.
                        if (!seen.Add(name + "|" + version + "|" + (source == AppSource.Win32User ? "u" : "m"))) continue;
                        var windowsInstaller = Convert.ToInt32(k.GetValue("WindowsInstaller") ?? 0, CultureInfo.InvariantCulture) == 1;
                        var uninstall = k.GetValue("UninstallString") as string;
                        string? productCode = null;
                        if (GuidRx.IsMatch(keyName) && (windowsInstaller || (uninstall?.Contains("msiexec", StringComparison.OrdinalIgnoreCase) ?? false)))
                            productCode = GuidRx.Match(keyName).Value;
                        app = new InstalledApp
                        {
                            Id = $"{source}:{keyName}",
                            Name = name,
                            Publisher = (k.GetValue("Publisher") as string ?? "").Trim(),
                            Version = version,
                            Source = source,
                            InstallLocation = CleanPath(k.GetValue("InstallLocation") as string),
                            UninstallString = uninstall,
                            QuietUninstallString = k.GetValue("QuietUninstallString") as string,
                            ProductCode = productCode,
                            DisplayIcon = CleanPath((k.GetValue("DisplayIcon") as string)?.Split(',')[0]),
                            RegistryKeyPath = $@"{(hive == RegistryHive.LocalMachine ? "HKLM" : "HKCU")}\{path}\{keyName}|{view}",
                            EstimatedSizeBytes = Convert.ToInt64(k.GetValue("EstimatedSize") ?? 0, CultureInfo.InvariantCulture) * 1024,
                            InstallDate = ParseDate(k.GetValue("InstallDate") as string),
                            SystemComponent = Convert.ToInt32(k.GetValue("SystemComponent") ?? 0, CultureInfo.InvariantCulture) == 1,
                            NoRemove = Convert.ToInt32(k.GetValue("NoRemove") ?? 0, CultureInfo.InvariantCulture) == 1,
                            ReleaseType = k.GetValue("ReleaseType") as string,
                            ParentKeyName = k.GetValue("ParentKeyName") as string,
                        };
                    }
                    catch { }
                    if (app != null) yield return app;
                }
            }
        }
    }

    private static string? CleanPath(string? p)
    {
        if (string.IsNullOrWhiteSpace(p)) return null;
        p = p.Trim().Trim('"').Trim();
        return p.Length == 0 ? null : Environment.ExpandEnvironmentVariables(p).TrimEnd('\\');
    }

    private static DateTime? ParseDate(string? s) =>
        s != null && DateTime.TryParseExact(s.Trim(), "yyyyMMdd", CultureInfo.InvariantCulture, DateTimeStyles.None, out var d) ? d : null;

    private sealed class AppxJson
    {
        public string? Name { get; set; }
        public string? PackageFullName { get; set; }
        public string? Publisher { get; set; }
        public string? Version { get; set; }
        public string? InstallLocation { get; set; }
        public bool IsFramework { get; set; }
        public bool NonRemovable { get; set; }
        public int SignatureKind { get; set; }
    }

    private static async Task<List<InstalledApp>> LoadStoreAsync(CancellationToken ct)
    {
        var list = new List<InstalledApp>();
        var json = await ProcessRunner.PowerShellAsync(
            "Get-AppxPackage | Select-Object Name,PackageFullName,Publisher,@{n='Version';e={$_.Version.ToString()}},InstallLocation,IsFramework,NonRemovable,@{n='SignatureKind';e={[int]$_.SignatureKind}} | ConvertTo-Json -Compress -Depth 2", ct);
        if (string.IsNullOrWhiteSpace(json)) return list;
        List<AppxJson>? items;
        try
        {
            items = json.TrimStart().StartsWith('[')
                ? JsonSerializer.Deserialize<List<AppxJson>>(json)
                : new List<AppxJson> { JsonSerializer.Deserialize<AppxJson>(json)! };
        }
        catch { return list; }
        foreach (var x in items ?? new())
        {
            if (string.IsNullOrEmpty(x.Name) || string.IsNullOrEmpty(x.PackageFullName)) continue;
            // SignatureKind: 0 None, 1 Developer, 2 Enterprise, 3 Store, 4 System
            list.Add(new InstalledApp
            {
                Id = "Store:" + x.PackageFullName,
                Name = FriendlyStoreName(x.Name, x.InstallLocation),
                PackageName = x.Name,
                PackageFullName = x.PackageFullName,
                Publisher = PublisherName(x.Publisher),
                Version = x.Version ?? "",
                Source = AppSource.Store,
                InstallLocation = x.InstallLocation,
                IsFramework = x.IsFramework,
                NonRemovable = x.NonRemovable,
                SignatureKind = x.SignatureKind switch { 4 => "System", 3 => "Store", 2 => "Enterprise", 1 => "Developer", _ => "None" },
                InstallDate = SafeCreation(x.InstallLocation),
            });
        }
        return list;
    }

    private static DateTime? SafeCreation(string? dir)
    {
        try { return dir != null && Directory.Exists(dir) ? Directory.GetCreationTime(dir) : null; } catch { return null; }
    }

    private static string PublisherName(string? publisherDn)
    {
        if (string.IsNullOrEmpty(publisherDn)) return "";
        var m = Regex.Match(publisherDn, @"CN=([^,]+)");
        return m.Success ? m.Groups[1].Value.Trim('"') : publisherDn;
    }

    /// <summary>Gets the display name from AppxManifest.xml if it is plain text (not ms-resource), otherwise derives it from the package name.</summary>
    private static string FriendlyStoreName(string packageName, string? installLocation)
    {
        try
        {
            if (installLocation != null)
            {
                var manifest = Path.Combine(installLocation, "AppxManifest.xml");
                if (File.Exists(manifest))
                {
                    var doc = XDocument.Load(manifest);
                    var dn = doc.Descendants().FirstOrDefault(e => e.Name.LocalName == "DisplayName")?.Value;
                    if (!string.IsNullOrWhiteSpace(dn) && !dn.StartsWith("ms-resource", StringComparison.OrdinalIgnoreCase)) return dn.Trim();
                }
            }
        }
        catch { }
        var n = packageName;
        var dot = n.IndexOf('.');
        if (dot > 0 && dot < n.Length - 1) n = n[(dot + 1)..];
        return Regex.Replace(n.Replace('.', ' '), "(?<=[a-z])(?=[A-Z])", " ");
    }

    // ---------------- Prefetch: last time each .exe was run ----------------
    /// <summary>EXE name (upper case) -> last run time (UTC). Requires Admin to read C:\Windows\Prefetch.</summary>
    public static Dictionary<string, DateTime> LoadPrefetch()
    {
        var map = new Dictionary<string, DateTime>(StringComparer.OrdinalIgnoreCase);
        try
        {
            var dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "Prefetch");
            foreach (var f in new DirectoryInfo(dir).EnumerateFiles("*.pf"))
            {
                // Format: NAME.EXE-1A2B3C4D.pf
                var dash = f.Name.LastIndexOf('-');
                if (dash <= 0) continue;
                var exe = f.Name[..dash];
                var t = f.LastWriteTimeUtc;
                if (!map.TryGetValue(exe, out var cur) || t > cur) map[exe] = t;
            }
        }
        catch { }
        return map;
    }

    private static void ComputeSizeAndUsage(InstalledApp a, FileIndex? index, Dictionary<string, DateTime> prefetch)
    {
        var dir = a.InstallLocation;
        if (string.IsNullOrEmpty(dir) && a.DisplayIcon is { } icon && icon.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
            dir = Path.GetDirectoryName(icon);
        // Never treat a shared root (Program Files, Windows…) as the app's own folder.
        if (dir != null && IsTooBroad(dir)) dir = null;

        var exes = new List<string>();
        long size = 0;
        var di = index != null && dir != null ? index.FindByPath(dir) : -1;
        if (di >= 0 && index!.IsDirectory(di))
        {
            size = index.Size(di);
            var count = 0;
            foreach (var d in index.Descendants(di))
            {
                if (!index.IsDirectory(d) && index.NameSpan(d).EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) exes.Add(index.Name(d));
                if (++count > 50_000 || exes.Count > 300) break;
            }
        }
        else if (dir != null && Directory.Exists(dir))
        {
            try
            {
                exes.AddRange(Directory.EnumerateFiles(dir, "*.exe", new EnumerationOptions { RecurseSubdirectories = true, MaxRecursionDepth = 3, IgnoreInaccessible = true })
                    .Take(300).Select(Path.GetFileName)!);
            }
            catch { }
        }
        if (a.DisplayIcon is { } ic && ic.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) exes.Add(Path.GetFileName(ic));

        a.SizeBytes = size > 0 ? size : a.EstimatedSizeBytes;
        if (dir != null && di < 0 && a.SizeBytes == 0 && a.Source == AppSource.Store)
        {
            try { a.SizeBytes = new DirectoryInfo(dir).EnumerateFiles("*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true }).Sum(f => f.Length); }
            catch { }
        }

        DateTime? last = null;
        foreach (var e in exes)
        {
            if (e.StartsWith("unins", StringComparison.OrdinalIgnoreCase) || e.Contains("uninstall", StringComparison.OrdinalIgnoreCase)
                || e.Contains("update", StringComparison.OrdinalIgnoreCase) || e.Contains("crash", StringComparison.OrdinalIgnoreCase)) continue;
            if (prefetch.TryGetValue(e, out var t) && (last == null || t > last)) last = t;
        }
        if (last != null)
        {
            a.LastUsedUtc = last;
            a.LastUsedSource = "Prefetch";
        }
    }

    private static bool IsTooBroad(string dir)
    {
        var d = dir.TrimEnd('\\');
        if (d.Length <= 3) return true;
        string[] broad =
        {
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),
            Environment.GetFolderPath(Environment.SpecialFolder.Windows),
            Environment.GetFolderPath(Environment.SpecialFolder.System),
            Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs"),
            Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
        };
        return broad.Any(b => b.Length > 0 && string.Equals(b.TrimEnd('\\'), d, StringComparison.OrdinalIgnoreCase));
    }
}
