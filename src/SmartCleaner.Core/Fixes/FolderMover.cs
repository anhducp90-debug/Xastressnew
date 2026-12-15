using System.Runtime.InteropServices;
using SmartCleaner.Core.Cleanup;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Fixes;

/// <summary>
/// Moves large folders off drive C: without breaking applications:
/// - MoveWithJunction: copy to the new drive -> rename the original -> create a junction -> delete the original.
///   If any step fails, roll back to the original state.
/// - MoveKnownFolder: move Documents/Downloads/Desktop... the official way (SHSetKnownFolderPath).
/// </summary>
public static class FolderMover
{
    public static async Task MoveWithJunctionAsync(string source, string destination, IProgress<string>? log, CancellationToken ct)
    {
        source = source.TrimEnd('\\', '/');
        destination = destination.TrimEnd('\\', '/');
        if (!Directory.Exists(source)) throw new DirectoryNotFoundException(source);
        if (NativeMethods.IsReparsePoint(source)) throw new InvalidOperationException("Thư mục này đã là junction/symlink.");
        if (Directory.Exists(destination) && Directory.EnumerateFileSystemEntries(destination).Any())
            throw new InvalidOperationException("Thư mục đích đã tồn tại và không trống: " + destination);
        if (string.Equals(Path.GetPathRoot(source), Path.GetPathRoot(destination), StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Thư mục đích phải nằm trên ổ đĩa khác.");

        log?.Report($"1/4 Sao chép {source} -> {destination} ...");
        var copied = 0;
        await Task.Run(() => CleanupExecutor.CopyDirectory(source, destination,
            new Progress<string>(_ => { if (++copied % 500 == 0) log?.Report($"   đã sao chép {copied} tệp..."); })), ct);

        var backup = source + ".smartcleaner-old";
        log?.Report("2/4 Đổi tên thư mục gốc (để có thể hoàn tác)...");
        Directory.Move(source, backup);
        try
        {
            log?.Report("3/4 Tạo junction tại vị trí cũ...");
            var r = await ProcessRunner.RunAsync(ProcessRunner.SystemTool("cmd.exe"),
                $"/c mklink /J \"{source}\" \"{destination}\"", log, ct);
            if (r.ExitCode != 0 || !Directory.Exists(source)) throw new IOException("Không tạo được junction (mklink /J).");
        }
        catch
        {
            log?.Report("Lỗi – đang hoàn tác...");
            try { if (Directory.Exists(source)) Directory.Delete(source, false); } catch { }
            Directory.Move(backup, source);
            throw;
        }

        log?.Report("4/4 Xoá dữ liệu gốc trên ổ C: ...");
        await Task.Run(() => CleanupExecutor.DeleteDirectoryNoFollow(backup), ct);
        AuditLog.Write($"DI CHUYỂN + JUNCTION  {source}  ->  {destination}");
        log?.Report("Hoàn tất. Ứng dụng vẫn truy cập đường dẫn cũ bình thường.");
    }

    // ---------- Known folders ----------
    public sealed record KnownFolderInfo(string Name, Guid Id, Environment.SpecialFolder? Special);

    public static readonly KnownFolderInfo[] UserFolders =
    {
        new("Downloads", new Guid("374DE290-123F-4565-9164-39C4925E467B"), null),
        new("Documents", new Guid("FDD39AD0-238F-46AF-ADB4-6C85480369C7"), Environment.SpecialFolder.MyDocuments),
        new("Desktop", new Guid("B4BFCC3A-DB2C-424C-B029-7FE99A87C641"), Environment.SpecialFolder.Desktop),
        new("Pictures", new Guid("33E28130-4E1E-4676-835A-98395C3BC3BB"), Environment.SpecialFolder.MyPictures),
        new("Videos", new Guid("18989B1D-99B5-455B-841C-AB7C74E4DDFC"), Environment.SpecialFolder.MyVideos),
        new("Music", new Guid("4BD8D571-6D19-48D3-BE97-422220080E43"), Environment.SpecialFolder.MyMusic),
    };

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHSetKnownFolderPath([MarshalAs(UnmanagedType.LPStruct)] Guid rfid, uint dwFlags, IntPtr hToken, string pszPath);

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHGetKnownFolderPath([MarshalAs(UnmanagedType.LPStruct)] Guid rfid, uint dwFlags, IntPtr hToken, out IntPtr ppszPath);

    public static string? GetKnownFolderPath(Guid id)
    {
        if (!OperatingSystem.IsWindows()) return null;
        if (SHGetKnownFolderPath(id, 0, IntPtr.Zero, out var p) != 0) return null;
        var s = Marshal.PtrToStringUni(p);
        Marshal.FreeCoTaskMem(p);
        return s;
    }

    public static async Task MoveKnownFolderAsync(KnownFolderInfo folder, string newPath, IProgress<string>? log, CancellationToken ct)
    {
        var current = GetKnownFolderPath(folder.Id) ?? throw new InvalidOperationException("Không xác định được vị trí hiện tại.");
        if (string.Equals(Path.GetPathRoot(current), Path.GetPathRoot(newPath), StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Vị trí mới phải nằm trên ổ khác.");
        if (current.Contains("OneDrive", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Thư mục đang được OneDrive quản lý – hãy tắt sao lưu thư mục trong OneDrive trước.");
        Directory.CreateDirectory(newPath);

        log?.Report($"1/3 Sao chép nội dung {current} -> {newPath} ...");
        var n = 0;
        await Task.Run(() =>
        {
            foreach (var entry in new DirectoryInfo(current).EnumerateFileSystemInfos())
            {
                ct.ThrowIfCancellationRequested();
                var target = Path.Combine(newPath, entry.Name);
                if (entry is DirectoryInfo d)
                {
                    if ((d.Attributes & FileAttributes.ReparsePoint) != 0) continue;
                    CleanupExecutor.CopyDirectory(d.FullName, target);
                }
                else if (entry is FileInfo f)
                {
                    if (!File.Exists(target)) f.CopyTo(target);
                }
                if (++n % 50 == 0) log?.Report($"   {n} mục...");
            }
        }, ct);

        log?.Report("2/3 Cập nhật vị trí thư mục trong Windows...");
        var hr = SHSetKnownFolderPath(folder.Id, 0, IntPtr.Zero, newPath);
        if (hr != 0) throw new InvalidOperationException($"SHSetKnownFolderPath lỗi 0x{hr:X8}. Dữ liệu gốc chưa bị xoá.");

        log?.Report("3/3 Xoá bản gốc trên ổ C: ...");
        await Task.Run(() =>
        {
            foreach (var entry in new DirectoryInfo(current).EnumerateFileSystemInfos())
            {
                try
                {
                    if (entry is DirectoryInfo d) CleanupExecutor.DeleteDirectoryNoFollow(d.FullName);
                    else
                    {
                        if (entry.Name.Equals("desktop.ini", StringComparison.OrdinalIgnoreCase)) continue;
                        entry.Delete();
                    }
                }
                catch (Exception ex) { log?.Report($"   bỏ qua {entry.FullName}: {ex.Message}"); }
            }
        }, ct);
        AuditLog.Write($"CHUYỂN THƯ MỤC {folder.Name}: {current} -> {newPath}");
        log?.Report("Hoàn tất. Có thể cần đăng xuất/đăng nhập lại để Explorer cập nhật.");
    }
}
