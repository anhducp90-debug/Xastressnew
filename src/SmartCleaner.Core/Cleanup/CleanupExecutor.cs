using System.Text.Json;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Cleanup;

public enum CleanupMode
{
    /// <summary>Delete permanently: actually frees space right away.</summary>
    Permanent,
    /// <summary>Recycle Bin: can be undone, but space is ONLY freed after emptying the Recycle Bin.</summary>
    RecycleBin,
    /// <summary>Move to a quarantine folder on another drive: frees drive C: immediately and is restorable.</summary>
    QuarantineToOtherDrive,
}

public sealed class CleanupItem
{
    public required string Path { get; init; }
    public bool IsDirectory { get; init; }
    public long ExpectedSize { get; init; }
    /// <summary>LastWrite (UTC ticks) at scan time; 0 = do not check.</summary>
    public long ExpectedLastWriteTicks { get; init; }
    public bool AllowApplicationCategory { get; init; }
}

public sealed record CleanupProgress(int Done, int Total, string Current);

public sealed class CleanupResult
{
    public int Succeeded { get; set; }
    public int Failed { get; set; }
    public int SkippedBySafety { get; set; }
    public long FreedBytes { get; set; }
    public List<string> Errors { get; } = new();
    public List<string> SucceededPaths { get; } = new();
    public string? QuarantineFolder { get; set; }
}

public sealed class QuarantineEntry
{
    public string Original { get; set; } = "";
    public string Stored { get; set; } = "";
    public long Size { get; set; }
    public bool IsDirectory { get; set; }
}

/// <summary>
/// Runs the cleanup with several safety layers:
/// 1) Re-classify the path at delete time (never touch Protected/Excluded);
/// 2) Block known roots (profile, Documents, Windows...) and their ancestors;
/// 3) Re-check size/LastWrite against the scan (TOCTOU);
/// 4) Do not follow junctions/symlinks; 5) Write the audit log.
/// </summary>
public sealed class CleanupExecutor
{
    private readonly Classifier _classifier;
    private readonly HashSet<string> _blockedPaths;

    public CleanupExecutor(Classifier classifier)
    {
        _classifier = classifier;
        _blockedPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var f = classifier.Folders;
        foreach (var p in new[] { f.WindowsDir, f.SystemDrive, f.ProgramFiles, f.ProgramFilesX86, f.ProgramData, f.UsersRoot, f.UserProfile,
                     f.LocalAppData, f.RoamingAppData, f.Temp, f.Downloads })
            AddBlocked(p);
        foreach (var sf in new[] { Environment.SpecialFolder.MyDocuments, Environment.SpecialFolder.Desktop, Environment.SpecialFolder.MyPictures,
                     Environment.SpecialFolder.MyVideos, Environment.SpecialFolder.MyMusic })
            AddBlocked(Environment.GetFolderPath(sf));
        foreach (var d in DriveInfo.GetDrives()) AddBlocked(d.Name);
    }

    private void AddBlocked(string? p)
    {
        if (string.IsNullOrWhiteSpace(p)) return;
        var t = p.TrimEnd('\\', '/');
        _blockedPaths.Add(t.Length == 0 ? p : t);
    }

    public string? CheckSafety(CleanupItem item)
    {
        var path = item.Path.TrimEnd('\\', '/');
        if (path.Length < 4) return "Đường dẫn quá ngắn";
        foreach (var b in _blockedPaths)
        {
            if (path.Equals(b, StringComparison.OrdinalIgnoreCase)) return "Thư mục hệ thống/người dùng quan trọng";
            if (b.StartsWith(path + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase)) return "Chứa thư mục quan trọng bên trong";
        }

        var (cat, _) = _classifier.ClassifyPath(path, item.IsDirectory);
        switch (cat)
        {
            case Category.Protected: return "Tệp/thư mục được Windows bảo vệ";
            case Category.UserExcluded: return "Nằm trong danh sách loại trừ";
            case Category.Application when !item.AllowApplicationCategory: return "Thuộc ứng dụng – không xoá thủ công";
            case Category.Unknown: return "Không xác định được phân loại";
        }

        try
        {
            if (item.IsDirectory)
            {
                var di = new DirectoryInfo(path);
                if (!di.Exists) return "Không còn tồn tại";
                if ((di.Attributes & FileAttributes.ReparsePoint) != 0) return "Là junction/symlink";
            }
            else
            {
                var fi = new FileInfo(path);
                if (!fi.Exists) return "Không còn tồn tại";
                if ((fi.Attributes & FileAttributes.ReparsePoint) != 0) return "Là liên kết tượng trưng";
                if (item.ExpectedSize > 0 && fi.Length != item.ExpectedSize) return "Tệp đã thay đổi kể từ lúc quét";
                if (item.ExpectedLastWriteTicks > 0 && Math.Abs(fi.LastWriteTimeUtc.Ticks - item.ExpectedLastWriteTicks) > TimeSpan.TicksPerSecond * 2)
                    return "Tệp đã được sửa kể từ lúc quét";
            }
        }
        catch (Exception ex)
        {
            return "Không kiểm tra được: " + ex.Message;
        }
        return null;
    }

    public Task<CleanupResult> ExecuteAsync(IReadOnlyList<CleanupItem> items, CleanupMode mode, string? quarantineRoot,
        IProgress<CleanupProgress>? progress, CancellationToken ct) =>
        Task.Run(() => Execute(items, mode, quarantineRoot, progress, ct), ct);

    public CleanupResult Execute(IReadOnlyList<CleanupItem> items, CleanupMode mode, string? quarantineRoot,
        IProgress<CleanupProgress>? progress, CancellationToken ct)
    {
        var result = new CleanupResult();
        AuditLog.Write($"=== Bắt đầu dọn {items.Count} mục, chế độ: {mode} ===");
        var safe = new List<CleanupItem>(items.Count);
        foreach (var it in items)
        {
            var reason = CheckSafety(it);
            if (reason == null) safe.Add(it);
            else
            {
                result.SkippedBySafety++;
                if (result.Errors.Count < 500) result.Errors.Add($"[Bỏ qua] {it.Path}: {reason}");
            }
        }

        switch (mode)
        {
            case CleanupMode.RecycleBin: RecycleAll(safe, result, progress, ct); break;
            case CleanupMode.QuarantineToOtherDrive: QuarantineAll(safe, quarantineRoot, result, progress, ct); break;
            default: DeleteAll(safe, result, progress, ct); break;
        }

        AuditLog.Write($"=== Kết thúc: thành công {result.Succeeded}, lỗi {result.Failed}, bỏ qua (an toàn) {result.SkippedBySafety}, " +
                       $"giải phóng {Format.Bytes(result.FreedBytes)} ===");
        return result;
    }

    private static void DeleteAll(List<CleanupItem> items, CleanupResult result, IProgress<CleanupProgress>? progress, CancellationToken ct)
    {
        for (var k = 0; k < items.Count; k++)
        {
            ct.ThrowIfCancellationRequested();
            var it = items[k];
            if (k % 25 == 0) progress?.Report(new CleanupProgress(k, items.Count, it.Path));
            try
            {
                long freed;
                if (it.IsDirectory) freed = DeleteDirectoryNoFollow(it.Path);
                else
                {
                    var fi = new FileInfo(it.Path);
                    freed = fi.Length;
                    if (fi.IsReadOnly) fi.IsReadOnly = false;
                    fi.Delete();
                }
                result.Succeeded++;
                result.FreedBytes += freed;
                result.SucceededPaths.Add(it.Path);
                AuditLog.Write($"XOÁ  {it.Path}  ({Format.Bytes(freed)})");
            }
            catch (Exception ex)
            {
                result.Failed++;
                if (result.Errors.Count < 500) result.Errors.Add($"[Lỗi] {it.Path}: {ex.Message}");
            }
        }
        progress?.Report(new CleanupProgress(items.Count, items.Count, ""));
    }

    /// <summary>Recursive delete WITHOUT following junctions/symlinks (only the link itself is removed).</summary>
    public static long DeleteDirectoryNoFollow(string path)
    {
        long freed = 0;
        var di = new DirectoryInfo(path);
        if ((di.Attributes & FileAttributes.ReparsePoint) != 0)
        {
            di.Delete(false);
            return 0;
        }
        foreach (var entry in di.EnumerateFileSystemInfos("*", new EnumerationOptions { AttributesToSkip = 0, IgnoreInaccessible = false }))
        {
            if (entry is DirectoryInfo sub)
            {
                freed += DeleteDirectoryNoFollow(sub.FullName);
            }
            else if (entry is FileInfo f)
            {
                var len = (f.Attributes & FileAttributes.ReparsePoint) != 0 ? 0 : f.Length;
                if (f.IsReadOnly) f.IsReadOnly = false;
                f.Delete();
                freed += len;
            }
        }
        if ((di.Attributes & FileAttributes.ReadOnly) != 0) di.Attributes &= ~FileAttributes.ReadOnly;
        di.Delete(false);
        return freed;
    }

    private static void RecycleAll(List<CleanupItem> items, CleanupResult result, IProgress<CleanupProgress>? progress, CancellationToken ct)
    {
        const int Batch = 200;
        for (var start = 0; start < items.Count; start += Batch)
        {
            ct.ThrowIfCancellationRequested();
            var batch = items.Skip(start).Take(Batch).ToList();
            progress?.Report(new CleanupProgress(start, items.Count, batch[0].Path));
            var sizes = batch.Select(b => b.IsDirectory ? b.ExpectedSize : SafeLength(b.Path)).ToList();
            var code = NativeMethods.SendToRecycleBin(batch.Select(b => b.Path).ToList());
            for (var k = 0; k < batch.Count; k++)
            {
                var exists = batch[k].IsDirectory ? Directory.Exists(batch[k].Path) : File.Exists(batch[k].Path);
                if (!exists)
                {
                    result.Succeeded++;
                    result.FreedBytes += sizes[k];
                    result.SucceededPaths.Add(batch[k].Path);
                    AuditLog.Write($"THÙNG RÁC  {batch[k].Path}  ({Format.Bytes(sizes[k])})");
                }
                else
                {
                    result.Failed++;
                    if (result.Errors.Count < 500) result.Errors.Add($"[Lỗi] {batch[k].Path}: không chuyển được vào Thùng rác (mã {code}) – có thể đang được mở");
                }
            }
        }
        progress?.Report(new CleanupProgress(items.Count, items.Count, ""));
    }

    private static long SafeLength(string p)
    {
        try { return new FileInfo(p).Length; } catch { return 0; }
    }

    private static void QuarantineAll(List<CleanupItem> items, string? quarantineRoot, CleanupResult result,
        IProgress<CleanupProgress>? progress, CancellationToken ct)
    {
        if (string.IsNullOrEmpty(quarantineRoot))
        {
            result.Errors.Add("Chưa chọn ổ đĩa để cách ly.");
            result.Failed = items.Count;
            return;
        }
        var session = Path.Combine(quarantineRoot, "SmartCleaner.Quarantine", DateTime.Now.ToString("yyyyMMdd-HHmmss"));
        Directory.CreateDirectory(session);
        result.QuarantineFolder = session;
        var manifest = new List<QuarantineEntry>();

        for (var k = 0; k < items.Count; k++)
        {
            ct.ThrowIfCancellationRequested();
            var it = items[k];
            if (k % 10 == 0) progress?.Report(new CleanupProgress(k, items.Count, it.Path));
            try
            {
                var root = Path.GetPathRoot(it.Path) ?? "";
                var rel = it.Path[root.Length..];
                var driveTag = root.TrimEnd('\\', '/', ':').Replace(":", "");
                var dest = Path.Combine(session, string.IsNullOrEmpty(driveTag) ? "root" : driveTag, rel);
                Directory.CreateDirectory(Path.GetDirectoryName(dest)!);
                long size;
                if (it.IsDirectory)
                {
                    size = it.ExpectedSize;
                    MoveDirectoryAcrossVolumes(it.Path, dest);
                }
                else
                {
                    size = new FileInfo(it.Path).Length;
                    File.Move(it.Path, dest);
                }
                manifest.Add(new QuarantineEntry { Original = it.Path, Stored = dest, Size = size, IsDirectory = it.IsDirectory });
                result.Succeeded++;
                result.FreedBytes += size;
                result.SucceededPaths.Add(it.Path);
                AuditLog.Write($"CÁCH LY  {it.Path}  ->  {dest}  ({Format.Bytes(size)})");
            }
            catch (Exception ex)
            {
                result.Failed++;
                if (result.Errors.Count < 500) result.Errors.Add($"[Lỗi] {it.Path}: {ex.Message}");
            }
            if (k % 100 == 0) SaveManifest(session, manifest);
        }
        SaveManifest(session, manifest);
        progress?.Report(new CleanupProgress(items.Count, items.Count, ""));
    }

    private static void SaveManifest(string session, List<QuarantineEntry> manifest)
    {
        try
        {
            File.WriteAllText(Path.Combine(session, "manifest.json"),
                JsonSerializer.Serialize(manifest, new JsonSerializerOptions { WriteIndented = true }));
        }
        catch { }
    }

    /// <summary>Moves a directory to a different drive: copy everything, then delete the source (Directory.Move only works within one drive).</summary>
    public static void MoveDirectoryAcrossVolumes(string source, string dest, IProgress<string>? progress = null)
    {
        if (string.Equals(Path.GetPathRoot(source), Path.GetPathRoot(dest), StringComparison.OrdinalIgnoreCase))
        {
            Directory.Move(source, dest);
            return;
        }
        CopyDirectory(source, dest, progress);
        DeleteDirectoryNoFollow(source);
    }

    public static void CopyDirectory(string source, string dest, IProgress<string>? progress = null)
    {
        Directory.CreateDirectory(dest);
        var di = new DirectoryInfo(source);
        foreach (var entry in di.EnumerateFileSystemInfos("*", new EnumerationOptions { AttributesToSkip = 0, IgnoreInaccessible = false }))
        {
            var target = Path.Combine(dest, entry.Name);
            if (entry is DirectoryInfo sub)
            {
                if ((sub.Attributes & FileAttributes.ReparsePoint) != 0) continue; // do not copy junctions
                CopyDirectory(sub.FullName, target, progress);
            }
            else if (entry is FileInfo f)
            {
                progress?.Report(f.FullName);
                f.CopyTo(target, overwrite: false);
                File.SetAttributes(target, f.Attributes & ~FileAttributes.ReparsePoint);
            }
        }
    }

    /// <summary>Lists the quarantine sessions on a drive.</summary>
    public static List<(string Folder, List<QuarantineEntry> Entries)> ListQuarantine()
    {
        var list = new List<(string, List<QuarantineEntry>)>();
        foreach (var d in DriveInfo.GetDrives())
        {
            try
            {
                if (!d.IsReady) continue;
                var q = Path.Combine(d.RootDirectory.FullName, "SmartCleaner.Quarantine");
                if (!Directory.Exists(q)) continue;
                foreach (var s in Directory.GetDirectories(q))
                {
                    var mf = Path.Combine(s, "manifest.json");
                    if (!File.Exists(mf)) continue;
                    var entries = JsonSerializer.Deserialize<List<QuarantineEntry>>(File.ReadAllText(mf)) ?? new();
                    list.Add((s, entries));
                }
            }
            catch { }
        }
        return list.OrderByDescending(x => x.Item1).ToList();
    }

    /// <summary>Restores an entire quarantine session to its original locations.</summary>
    public static (int Ok, int Fail) RestoreQuarantine(string sessionFolder)
    {
        var mf = Path.Combine(sessionFolder, "manifest.json");
        var entries = JsonSerializer.Deserialize<List<QuarantineEntry>>(File.ReadAllText(mf)) ?? new();
        int ok = 0, fail = 0;
        var remaining = new List<QuarantineEntry>();
        foreach (var e in entries)
        {
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(e.Original)!);
                if (e.IsDirectory) MoveDirectoryAcrossVolumes(e.Stored, e.Original);
                else File.Move(e.Stored, e.Original);
                ok++;
                AuditLog.Write($"KHÔI PHỤC  {e.Stored}  ->  {e.Original}");
            }
            catch (Exception ex)
            {
                fail++;
                remaining.Add(e);
                AuditLog.Write($"KHÔI PHỤC LỖI  {e.Original}: {ex.Message}");
            }
        }
        File.WriteAllText(mf, JsonSerializer.Serialize(remaining, new JsonSerializerOptions { WriteIndented = true }));
        if (remaining.Count == 0)
        {
            try { Directory.Delete(sessionFolder, true); } catch { }
        }
        return (ok, fail);
    }

    /// <summary>Removes empty directories left behind under junk roots (never removes the rule's root folder itself).</summary>
    public static int PruneEmptyJunkDirectories(FileIndex index, IEnumerable<int> deletedFiles)
    {
        var candidates = new HashSet<int>();
        foreach (var f in deletedFiles)
        {
            for (var d = index.Parent(f); d >= 0; d = index.Parent(d))
            {
                var p = index.Parent(d);
                if (p < 0 || index.Category(d) != Category.SystemJunk || index.Category(p) != Category.SystemJunk
                    || index.RuleId(p) != index.RuleId(d)) break;
                if (!candidates.Add(d)) break;
            }
        }
        var removed = 0;
        // Deeper directories have larger indices => delete in descending order.
        foreach (var d in candidates.OrderByDescending(x => x))
        {
            try
            {
                var path = index.FullPath(d);
                if (Directory.Exists(path) && !Directory.EnumerateFileSystemEntries(path).Any())
                {
                    Directory.Delete(path, false);
                    removed++;
                }
            }
            catch { }
        }
        return removed;
    }
}
