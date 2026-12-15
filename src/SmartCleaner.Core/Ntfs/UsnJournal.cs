using System.Buffers.Binary;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace SmartCleaner.Core.Ntfs;

public readonly record struct UsnJournalInfo(ulong JournalId, long FirstUsn, long NextUsn, long LowestValidUsn);

public readonly record struct UsnChange(long RecordNumber, long ParentRecordNumber, uint Reason, string Name);

/// <summary>
/// Reads the NTFS USN Journal: the list of every change (create/delete/rename/write) since a USN mark.
/// Used to update the saved MFT snapshot without re-reading the whole MFT.
/// </summary>
public static class UsnJournal
{
    private const uint FSCTL_QUERY_USN_JOURNAL = 0x000900F4;
    private const uint FSCTL_READ_USN_JOURNAL = 0x000900BB;
    public const uint USN_REASON_FILE_DELETE = 0x00000200;

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool DeviceIoControl(SafeFileHandle hDevice, uint code, IntPtr inBuf, int inSize, IntPtr outBuf, int outSize,
        out int bytesReturned, IntPtr overlapped);

    public static UsnJournalInfo? Query(SafeFileHandle volume)
    {
        if (!OperatingSystem.IsWindows()) return null;
        var buf = Marshal.AllocHGlobal(64);
        try
        {
            if (!DeviceIoControl(volume, FSCTL_QUERY_USN_JOURNAL, IntPtr.Zero, 0, buf, 64, out _, IntPtr.Zero)) return null;
            return new UsnJournalInfo(
                (ulong)Marshal.ReadInt64(buf, 0),
                Marshal.ReadInt64(buf, 8),
                Marshal.ReadInt64(buf, 16),
                Marshal.ReadInt64(buf, 24));
        }
        finally { Marshal.FreeHGlobal(buf); }
    }

    /// <summary>
    /// Reads every change from <paramref name="startUsn"/> to the end of the journal.
    /// Returns null if there are too many changes (a full scan is faster) or on read failure.
    /// </summary>
    public static List<UsnChange>? ReadChanges(SafeFileHandle volume, ulong journalId, long startUsn, int maxChanges, CancellationToken ct)
    {
        if (!OperatingSystem.IsWindows()) return null;
        const int outSize = 1 << 20;
        var inBuf = Marshal.AllocHGlobal(40);
        var outBuf = Marshal.AllocHGlobal(outSize);
        var result = new List<UsnChange>();
        try
        {
            var managed = new byte[outSize];
            var usn = startUsn;
            while (true)
            {
                ct.ThrowIfCancellationRequested();
                // READ_USN_JOURNAL_DATA_V0
                Marshal.WriteInt64(inBuf, 0, usn);
                Marshal.WriteInt32(inBuf, 8, unchecked((int)0xFFFFFFFF)); // ReasonMask: all
                Marshal.WriteInt32(inBuf, 12, 0);                       // ReturnOnlyOnClose
                Marshal.WriteInt64(inBuf, 16, 0);                       // Timeout
                Marshal.WriteInt64(inBuf, 24, 0);                       // BytesToWaitFor
                Marshal.WriteInt64(inBuf, 32, (long)journalId);
                if (!DeviceIoControl(volume, FSCTL_READ_USN_JOURNAL, inBuf, 40, outBuf, outSize, out var returned, IntPtr.Zero))
                    return null;
                if (returned <= 8) break;
                Marshal.Copy(outBuf, managed, 0, returned);
                var nextUsn = ParseRecords(managed.AsSpan(0, returned), result);
                if (result.Count > maxChanges) return null;
                if (nextUsn == usn) break;
                usn = nextUsn;
            }
            return result;
        }
        finally
        {
            Marshal.FreeHGlobal(inBuf);
            Marshal.FreeHGlobal(outBuf);
        }
    }

    /// <summary>Parses the output buffer of FSCTL_READ_USN_JOURNAL (8-byte next USN + USN_RECORD_V2/V3 records). Returns the next USN.</summary>
    public static long ParseRecords(ReadOnlySpan<byte> buf, List<UsnChange> output)
    {
        var next = BinaryPrimitives.ReadInt64LittleEndian(buf);
        var p = 8;
        while (p + 8 <= buf.Length)
        {
            var len = (int)BinaryPrimitives.ReadUInt32LittleEndian(buf[p..]);
            if (len < 60 || p + len > buf.Length) break;
            var r = buf.Slice(p, len);
            var major = BinaryPrimitives.ReadUInt16LittleEndian(r[4..]);
            long frn, parent;
            uint reason;
            int nameLen, nameOff;
            if (major == 2)
            {
                frn = (long)(BinaryPrimitives.ReadUInt64LittleEndian(r[8..]) & 0xFFFFFFFFFFFF);
                parent = (long)(BinaryPrimitives.ReadUInt64LittleEndian(r[16..]) & 0xFFFFFFFFFFFF);
                reason = BinaryPrimitives.ReadUInt32LittleEndian(r[40..]);
                nameLen = BinaryPrimitives.ReadUInt16LittleEndian(r[56..]);
                nameOff = BinaryPrimitives.ReadUInt16LittleEndian(r[58..]);
            }
            else if (major == 3 && len >= 76)
            {
                // 128-bit FRN: on NTFS the low 64 bits hold the usual reference.
                frn = (long)(BinaryPrimitives.ReadUInt64LittleEndian(r[8..]) & 0xFFFFFFFFFFFF);
                parent = (long)(BinaryPrimitives.ReadUInt64LittleEndian(r[24..]) & 0xFFFFFFFFFFFF);
                reason = BinaryPrimitives.ReadUInt32LittleEndian(r[56..]);
                nameLen = BinaryPrimitives.ReadUInt16LittleEndian(r[72..]);
                nameOff = BinaryPrimitives.ReadUInt16LittleEndian(r[74..]);
            }
            else
            {
                p += len;
                continue;
            }
            var name = nameOff + nameLen <= len ? MemoryMarshal.Cast<byte, char>(r.Slice(nameOff, nameLen)).ToString() : "";
            output.Add(new UsnChange(frn, parent, reason, name));
            p += len;
        }
        return next;
    }
}
