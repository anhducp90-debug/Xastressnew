using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Ntfs;

/// <summary>
/// Gets an MFT snapshot for an NTFS drive, preferring: (1) saved snapshot + USN Journal changes
/// (only re-reads changed records), (2) reading the whole MFT. Throws if neither is possible
/// (not admin, not NTFS…) – the caller then falls back to directory enumeration.
/// </summary>
public static class MftScanService
{
    public const int MaxUsnChanges = 300_000;

    public static string CacheDirectory
    {
        get
        {
            var baseDir = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            if (string.IsNullOrEmpty(baseDir)) baseDir = Path.GetTempPath();
            return Path.Combine(baseDir, "SmartCleaner", "cache");
        }
    }

    /// <summary>Can this drive be read through the MFT? Returns null if yes, otherwise the reason.</summary>
    public static string? WhyNotSupported(string root)
    {
        if (!OperatingSystem.IsWindows()) return "không phải Windows";
        if (!Elevation.IsAdministrator) return "cần quyền Admin";
        var r = root.TrimEnd('\\', '/');
        if (r.Length != 2 || r[1] != ':') return "chỉ áp dụng cho cả ổ đĩa";
        try
        {
            var d = new DriveInfo(root);
            if (!string.Equals(d.DriveFormat, "NTFS", StringComparison.OrdinalIgnoreCase)) return $"định dạng {d.DriveFormat}";
        }
        catch (Exception ex) { return ex.Message; }
        return null;
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern SafeFileHandle CreateFileW(string name, uint access, uint share, IntPtr sa, uint disposition, uint flags, IntPtr template);

    public static SafeFileHandle OpenVolume(string root)
    {
        var letter = root.TrimEnd('\\', '/');
        var h = CreateFileW(@"\\.\" + letter, 0x80000000 /*GENERIC_READ*/, 3 /*share read|write*/, IntPtr.Zero, 3 /*OPEN_EXISTING*/, 0, IntPtr.Zero);
        if (h.IsInvalid) throw new UnauthorizedAccessException($"Không mở được ổ {letter} (mã lỗi {Marshal.GetLastWin32Error()}).");
        return h;
    }

    public sealed record Result(MftSnapshot Snapshot, string Method, TimeSpan ReadTime);

    public static Result GetSnapshot(string root, bool useUsnCache, IProgress<string>? status, CancellationToken ct)
    {
        var sw = System.Diagnostics.Stopwatch.StartNew();
        using var volume = OpenVolume(root);
        using var reader = new MftReader(volume, ownsHandle: false);
        var journal = UsnJournal.Query(volume);
        var cachePath = Path.Combine(CacheDirectory, $"mft-{reader.VolumeSerial:X16}.bin");

        MftSnapshot? snap = null;
        var method = "";
        if (useUsnCache && journal is { } j)
        {
            var cached = MftSnapshot.TryLoad(cachePath);
            if (cached != null && cached.VolumeSerial == reader.VolumeSerial && cached.JournalId == j.JournalId
                && cached.NextUsn >= j.LowestValidUsn && cached.NextUsn <= j.NextUsn)
            {
                status?.Report($"{root} – đọc USN Journal từ lần quét trước...");
                var changes = UsnJournal.ReadChanges(volume, j.JournalId, cached.NextUsn, MaxUsnChanges, ct);
                if (changes != null)
                {
                    var records = new HashSet<long>(changes.Select(c => c.RecordNumber));
                    status?.Report($"{root} – cập nhật {records.Count:N0} bản ghi đã thay đổi...");
                    cached.EnsureCapacity(reader.RecordCount);
                    foreach (var rec in records)
                    {
                        ct.ThrowIfCancellationRequested();
                        ApplyRecord(reader, cached, rec);
                    }
                    cached.RecountInUse();
                    snap = cached;
                    method = $"MFT + USN Journal ({records.Count:N0} thay đổi)";
                }
            }
        }

        if (snap == null)
        {
            status?.Report($"{root} – đang đọc MFT ({reader.RecordCount:N0} bản ghi)...");
            snap = MftSnapshot.FromReader(reader,
                new Progress<double>(p => status?.Report($"{root} – đang đọc MFT {p:P0}")), ct);
            method = "Đọc trực tiếp MFT";
        }

        if (journal is { } jj)
        {
            // Note the USN taken BEFORE reading => changes made during the scan are re-read next time.
            snap.JournalId = jj.JournalId;
            snap.NextUsn = jj.NextUsn;
            try { snap.Save(cachePath); }
            catch { /* drive full / no write permission: just skip the cache */ }
        }
        return new Result(snap, method, sw.Elapsed);
    }

    /// <summary>Re-reads 1 record from the MFT (following the base record if it is an extension record) and updates the snapshot.</summary>
    public static void ApplyRecord(MftReader reader, MftSnapshot snap, long rec)
    {
        var info = reader.ReadRecordFull(rec);
        if (info == null)
        {
            // Extension record: re-read the base record it belongs to.
            var raw = reader.ReadRecordRaw(rec);
            if (raw == null) return;
            var baseRec = (long)(BitConverter.ToUInt64(raw, 0x20) & 0xFFFFFFFFFFFF);
            info = reader.ReadRecordFull(baseRec);
            if (info == null) return;
        }
        snap.Replace(info);
    }
}
