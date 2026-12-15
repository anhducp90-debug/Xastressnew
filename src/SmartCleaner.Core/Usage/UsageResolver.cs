using System.Globalization;
using Microsoft.Win32;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Usage;

/// <summary>Collected evidence: file path -> time it was last opened (UTC ticks) + source.</summary>
public sealed class UsageEvidence
{
    public Dictionary<string, (long Ticks, LastUsedSource Source)> Entries { get; } = new(StringComparer.OrdinalIgnoreCase);
    public bool LastAccessReliable { get; set; }
    public string LastAccessStatus { get; set; } = "";

    public void Add(string path, long ticks, LastUsedSource source)
    {
        if (string.IsNullOrWhiteSpace(path) || ticks <= 0) return;
        if (!Entries.TryGetValue(path, out var cur) || ticks > cur.Ticks) Entries[path] = (ticks, source);
    }
}

/// <summary>
/// Determines "last opened" by merging several sources, because NTFS LastAccessTime is often disabled.
/// Sources: Recent Items (.lnk), Office MRU (registry), LastAccess (only if NTFS has it enabled), LastWrite/Creation.
/// </summary>
public static class UsageResolver
{
    public static UsageEvidence Collect(KnownFolders folders)
    {
        var ev = new UsageEvidence();
        if (!OperatingSystem.IsWindows()) return ev;

        (ev.LastAccessReliable, ev.LastAccessStatus) = QueryLastAccessSetting();
        CollectRecentItems(folders, ev);
        CollectOfficeMru(ev);
        return ev;
    }

    private static void CollectRecentItems(KnownFolders folders, UsageEvidence ev)
    {
        if (string.IsNullOrEmpty(folders.RoamingAppData)) return;
        var recent = Path.Combine(folders.RoamingAppData, "Microsoft", "Windows", "Recent");
        if (!Directory.Exists(recent)) return;
        try
        {
            foreach (var lnk in Directory.EnumerateFiles(recent, "*.lnk"))
            {
                var target = LnkParser.GetTarget(lnk);
                if (target == null) continue;
                // The .lnk's write time = the last time the user opened the target.
                var t = File.GetLastWriteTimeUtc(lnk).Ticks;
                ev.Add(target, t, LastUsedSource.RecentItems);
            }
        }
        catch { }
    }

    private static void CollectOfficeMru(UsageEvidence ev)
    {
        if (!OperatingSystem.IsWindows()) return;
        try
        {
            using var office = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Office");
            if (office == null) return;
            foreach (var ver in office.GetSubKeyNames())
            {
                if (!double.TryParse(ver, NumberStyles.Float, CultureInfo.InvariantCulture, out _)) continue;
                foreach (var app in new[] { "Word", "Excel", "PowerPoint", "Access", "Visio", "Publisher" })
                {
                    using var appKey = office.OpenSubKey($@"{ver}\{app}");
                    if (appKey == null) continue;
                    ReadMruKey(appKey.OpenSubKey("File MRU"), ev);
                    using var userMru = appKey.OpenSubKey("User MRU");
                    if (userMru == null) continue;
                    foreach (var id in userMru.GetSubKeyNames())
                    {
                        using var k = userMru.OpenSubKey($@"{id}\File MRU");
                        ReadMruKey(k, ev);
                    }
                }
            }
        }
        catch { }
    }

    private static void ReadMruKey(RegistryKey? key, UsageEvidence ev)
    {
        if (key == null || !OperatingSystem.IsWindows()) return;
        using (key)
        {
            foreach (var name in key.GetValueNames())
            {
                if (key.GetValue(name) is string s && TryParseOfficeMru(s, out var path, out var ticks))
                    ev.Add(path, ticks, LastUsedSource.OfficeMru);
            }
        }
    }

    /// <summary>Format: "[F00000000][T01D9B3C1A2B3C4D0][O00000000]*C:\path\file.docx".</summary>
    public static bool TryParseOfficeMru(string value, out string path, out long utcTicks)
    {
        path = "";
        utcTicks = 0;
        var star = value.IndexOf('*');
        if (star < 0) return false;
        path = value[(star + 1)..];
        var t = value.IndexOf("[T", StringComparison.Ordinal);
        if (t < 0) return path.Length > 0;
        var end = value.IndexOf(']', t);
        if (end < 0) return false;
        if (long.TryParse(value.AsSpan(t + 2, end - t - 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture, out var ft) && ft > 0)
        {
            try { utcTicks = DateTime.FromFileTimeUtc(ft).Ticks; } catch { utcTicks = 0; }
        }
        return path.Length > 0;
    }

    /// <summary>Reads NtfsDisableLastAccessUpdate: low bit = 1 means LastAccess is NOT updated.</summary>
    public static (bool Reliable, string Status) QueryLastAccessSetting()
    {
        if (!OperatingSystem.IsWindows()) return (false, "Không phải Windows");
        try
        {
            using var k = Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Control\FileSystem");
            var v = k?.GetValue("NtfsDisableLastAccessUpdate");
            if (v == null) return (false, "Không xác định (mặc định coi như tắt)");
            var n = unchecked((uint)Convert.ToInt32(v, CultureInfo.InvariantCulture));
            var disabled = (n & 1) == 1;
            var managed = (n & 2) == 2 ? "do hệ thống quản lý" : "do người dùng đặt";
            return disabled ? (false, $"NTFS Last Access đang TẮT ({managed}) – dùng nguồn khác")
                            : (true, $"NTFS Last Access đang BẬT ({managed})");
        }
        catch
        {
            return (false, "Không đọc được cấu hình Last Access");
        }
    }

    /// <summary>Applies the evidence to the index: LastUsed = max(reliable sources).</summary>
    public static int Apply(FileIndex index, UsageEvidence evidence)
    {
        if (evidence.LastAccessReliable)
        {
            for (var i = 0; i < index.Count; i++)
            {
                if (index.IsDirectory(i)) continue;
                var la = index.LastAccessTicks(i);
                if (la > index.LastUsedTicks(i)) index.SetLastUsed(i, la, LastUsedSource.Accessed);
            }
        }

        var matched = 0;
        foreach (var (path, (ticks, source)) in evidence.Entries)
        {
            var i = index.FindByPath(path);
            if (i < 0 || index.IsDirectory(i)) continue;
            matched++;
            if (ticks >= index.LastUsedTicks(i)) index.SetLastUsed(i, ticks, source);
        }
        return matched;
    }
}
