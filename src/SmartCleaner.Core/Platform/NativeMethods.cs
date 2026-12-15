using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace SmartCleaner.Core.Platform;

/// <summary>Win32 P/Invoke. Every call is guarded with OperatingSystem.IsWindows().</summary>
public static class NativeMethods
{
    // ---------- Thread priority (background I/O mode) ----------
    private const int THREAD_MODE_BACKGROUND_BEGIN = 0x00010000;
    private const int THREAD_MODE_BACKGROUND_END = 0x00020000;

    [DllImport("kernel32.dll")] private static extern IntPtr GetCurrentThread();
    [DllImport("kernel32.dll", SetLastError = true)] private static extern bool SetThreadPriority(IntPtr hThread, int nPriority);

    public static void EnterBackgroundMode()
    {
        if (OperatingSystem.IsWindows()) SetThreadPriority(GetCurrentThread(), THREAD_MODE_BACKGROUND_BEGIN);
    }

    public static void LeaveBackgroundMode()
    {
        if (OperatingSystem.IsWindows()) SetThreadPriority(GetCurrentThread(), THREAD_MODE_BACKGROUND_END);
    }

    // ---------- Known folder ----------
    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHGetKnownFolderPath([MarshalAs(UnmanagedType.LPStruct)] Guid rfid, uint dwFlags, IntPtr hToken, out IntPtr ppszPath);

    private static readonly Guid FOLDERID_Downloads = new("374DE290-123F-4565-9164-39C4925E467B");

    public static string? TryGetDownloadsFolder()
    {
        if (!OperatingSystem.IsWindows()) return null;
        try
        {
            if (SHGetKnownFolderPath(FOLDERID_Downloads, 0, IntPtr.Zero, out var p) == 0)
            {
                var s = Marshal.PtrToStringUni(p);
                Marshal.FreeCoTaskMem(p);
                return s;
            }
        }
        catch { }
        return null;
    }

    // ---------- Seek penalty (HDD vs SSD) ----------
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern SafeFileHandle CreateFileW(string lpFileName, uint dwDesiredAccess, uint dwShareMode, IntPtr lpSecurityAttributes,
        uint dwCreationDisposition, uint dwFlagsAndAttributes, IntPtr hTemplateFile);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool DeviceIoControl(SafeFileHandle hDevice, uint dwIoControlCode, ref STORAGE_PROPERTY_QUERY lpInBuffer, int nInBufferSize,
        out DEVICE_SEEK_PENALTY_DESCRIPTOR lpOutBuffer, int nOutBufferSize, out int lpBytesReturned, IntPtr lpOverlapped);

    [StructLayout(LayoutKind.Sequential)]
    private struct STORAGE_PROPERTY_QUERY
    {
        public uint PropertyId;
        public uint QueryType;
        public byte AdditionalParameters;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct DEVICE_SEEK_PENALTY_DESCRIPTOR
    {
        public uint Version;
        public uint Size;
        [MarshalAs(UnmanagedType.U1)] public bool IncursSeekPenalty;
    }

    /// <summary>true = HDD (spinning disk), false = SSD, null = unknown.</summary>
    public static bool? HasSeekPenalty(string rootPath)
    {
        if (!OperatingSystem.IsWindows()) return null;
        try
        {
            var letter = rootPath.TrimEnd('\\', '/');
            if (letter.Length != 2 || letter[1] != ':') return null;
            using var h = CreateFileW(@"\\.\" + letter, 0, 3 /*read|write share*/, IntPtr.Zero, 3 /*OPEN_EXISTING*/, 0, IntPtr.Zero);
            if (h.IsInvalid) return null;
            var q = new STORAGE_PROPERTY_QUERY { PropertyId = 7 /*StorageDeviceSeekPenaltyProperty*/, QueryType = 0 };
            if (DeviceIoControl(h, 0x2D1400 /*IOCTL_STORAGE_QUERY_PROPERTY*/, ref q, Marshal.SizeOf<STORAGE_PROPERTY_QUERY>(),
                    out var d, Marshal.SizeOf<DEVICE_SEEK_PENALTY_DESCRIPTOR>(), out _, IntPtr.Zero))
                return d.IncursSeekPenalty;
        }
        catch { }
        return null;
    }

    // ---------- Recycle Bin ----------
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct SHFILEOPSTRUCTW
    {
        public IntPtr hwnd;
        public uint wFunc;
        public string pFrom;
        public string? pTo;
        public ushort fFlags;
        [MarshalAs(UnmanagedType.Bool)] public bool fAnyOperationsAborted;
        public IntPtr hNameMappings;
        public string? lpszProgressTitle;
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHFileOperationW(ref SHFILEOPSTRUCTW lpFileOp);

    private const uint FO_DELETE = 3;
    private const ushort FOF_SILENT = 0x0004, FOF_NOCONFIRMATION = 0x0010, FOF_ALLOWUNDO = 0x0040, FOF_NOERRORUI = 0x0400, FOF_WANTNUKEWARNING = 0x4000;

    /// <summary>Sends a batch of paths to the Recycle Bin. Returns the Win32 code (0 = OK).</summary>
    public static int SendToRecycleBin(IReadOnlyList<string> paths)
    {
        if (!OperatingSystem.IsWindows()) throw new PlatformNotSupportedException();
        if (paths.Count == 0) return 0;
        var from = string.Join('\0', paths) + "\0\0";
        var op = new SHFILEOPSTRUCTW
        {
            wFunc = FO_DELETE,
            pFrom = from,
            fFlags = FOF_ALLOWUNDO | FOF_NOCONFIRMATION | FOF_NOERRORUI | FOF_SILENT,
        };
        _ = FOF_WANTNUKEWARNING;
        return SHFileOperationW(ref op);
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct SHQUERYRBINFO
    {
        public int cbSize;
        public long i64Size;
        public long i64NumItems;
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHQueryRecycleBinW(string? pszRootPath, ref SHQUERYRBINFO pSHQueryRBInfo);

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHEmptyRecycleBinW(IntPtr hwnd, string? pszRootPath, uint dwFlags);

    public static (long Bytes, long Items) QueryRecycleBin(string? root = null)
    {
        if (!OperatingSystem.IsWindows()) return (0, 0);
        var info = new SHQUERYRBINFO { cbSize = Marshal.SizeOf<SHQUERYRBINFO>() };
        return SHQueryRecycleBinW(root, ref info) == 0 ? (info.i64Size, info.i64NumItems) : (0, 0);
    }

    public static bool EmptyRecycleBin(string? root = null)
    {
        if (!OperatingSystem.IsWindows()) return false;
        const uint SHERB_NOCONFIRMATION = 1, SHERB_NOPROGRESSUI = 2, SHERB_NOSOUND = 4;
        var hr = SHEmptyRecycleBinW(IntPtr.Zero, root, SHERB_NOCONFIRMATION | SHERB_NOPROGRESSUI | SHERB_NOSOUND);
        return hr == 0 || hr == unchecked((int)0x8000FFFF) /* E_UNEXPECTED: already empty */;
    }

    // ---------- System Restore ----------
    [StructLayout(LayoutKind.Sequential, Pack = 1, CharSet = CharSet.Unicode)]
    private struct RESTOREPOINTINFOW
    {
        public int dwEventType;
        public int dwRestorePtType;
        public long llSequenceNumber;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)] public string szDescription;
    }

    [StructLayout(LayoutKind.Sequential, Pack = 1)]
    private struct STATEMGRSTATUS
    {
        public int nStatus;
        public long llSequenceNumber;
    }

    [DllImport("srclient.dll", CharSet = CharSet.Unicode)]
    private static extern bool SRSetRestorePointW(ref RESTOREPOINTINFOW pRestorePtSpec, out STATEMGRSTATUS pSMgrStatus);

    /// <summary>Creates a System Restore point (requires Admin and System Protection enabled). Returns an error code (0 = OK).</summary>
    public static int CreateRestorePoint(string description)
    {
        if (!OperatingSystem.IsWindows()) return -1;
        try
        {
            var info = new RESTOREPOINTINFOW
            {
                dwEventType = 100, // BEGIN_SYSTEM_CHANGE
                dwRestorePtType = 12, // MODIFY_SETTINGS
                llSequenceNumber = 0,
                szDescription = description,
            };
            if (!SRSetRestorePointW(ref info, out var status)) return status.nStatus == 0 ? -1 : status.nStatus;
            info.dwEventType = 101; // END_SYSTEM_CHANGE
            info.llSequenceNumber = status.llSequenceNumber;
            SRSetRestorePointW(ref info, out _);
            return 0;
        }
        catch (Exception)
        {
            return -1;
        }
    }

    // ---------- Disk free space ----------
    public static (long Total, long Free) GetDiskSpace(string root)
    {
        try
        {
            var d = new DriveInfo(root);
            return (d.TotalSize, d.AvailableFreeSpace);
        }
        catch
        {
            return (0, 0);
        }
    }

    // ---------- Junction ----------
    public static bool IsReparsePoint(string path)
    {
        try { return (File.GetAttributes(path) & FileAttributes.ReparsePoint) != 0; }
        catch { return false; }
    }
}
