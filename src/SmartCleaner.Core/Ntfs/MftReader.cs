using System.Buffers.Binary;
using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32.SafeHandles;

namespace SmartCleaner.Core.Ntfs;

public delegate void RecordCallback(long recordNumber, ReadOnlySpan<byte> record);

/// <summary>One parsed MFT record (base record + attributes merged from its extension records).</summary>
public sealed class MftRecordInfo
{
    public long RecordNumber;
    public bool InUse;
    public bool IsDirectory;
    public long BaseRecord;          // 0 = this is a base record
    public uint Attributes;          // from $STANDARD_INFORMATION
    public long Created, Modified, Accessed; // FILETIME (UTC)
    public bool HasStandardInfo;
    public long DataSize = -1;        // logical size of the unnamed $DATA (-1 = not seen yet)
    public long DataAllocated;        // allocated (or compressed) size
    public List<(long Parent, string Name, byte Namespace)> Names = new(1);
    public List<long> AttributeListRecords = new();

    public void Reset()
    {
        RecordNumber = 0; InUse = false; IsDirectory = false; BaseRecord = 0; Attributes = 0;
        Created = Modified = Accessed = 0; HasStandardInfo = false; DataSize = -1; DataAllocated = 0;
        Names.Clear(); AttributeListRecords.Clear();
    }
}

/// <summary>
/// Reads the NTFS Master File Table straight from the volume (like WizTree/Everything):
/// one sequential read of the whole MFT instead of millions of directory-enumeration calls.
/// Handles: update-sequence fixups, fragmented MFT (data runs), extension records,
/// hard links (multiple $FILE_NAME), DOS 8.3 names, resident/non-resident $DATA, sparse/compressed.
/// Requires Administrator rights (opening \\.\C:).
/// </summary>
public sealed class MftReader : IDisposable
{
    private readonly SafeFileHandle _volume;
    private readonly bool _ownsHandle;

    public int BytesPerSector { get; }
    public int BytesPerCluster { get; }
    public int RecordSize { get; }
    public long MftStartLcn { get; }
    public ulong VolumeSerial { get; }
    public long MftSize { get; private set; }
    public long RecordCount => MftSize / RecordSize;
    public IReadOnlyList<(long Lcn, long Clusters)> MftRuns => _runs;

    private readonly List<(long Lcn, long Clusters)> _runs = new();

    public MftReader(SafeFileHandle volume, bool ownsHandle = true)
    {
        _volume = volume;
        _ownsHandle = ownsHandle;
        // Read 4 KB: a multiple of every sector size (512e and 4Kn) – raw volume reads must be sector-aligned.
        var boot = new byte[4096];
        ReadExact(boot, 0);
        if (Encoding.ASCII.GetString(boot, 3, 8) != "NTFS    ") throw new InvalidDataException("Không phải phân vùng NTFS.");
        BytesPerSector = BinaryPrimitives.ReadUInt16LittleEndian(boot.AsSpan(0x0B));
        int spc = boot[0x0D];
        if (spc > 0x80) spc = 1 << (256 - spc);
        BytesPerCluster = BytesPerSector * spc;
        MftStartLcn = BinaryPrimitives.ReadInt64LittleEndian(boot.AsSpan(0x30));
        var cpr = (sbyte)boot[0x40];
        RecordSize = cpr < 0 ? 1 << -cpr : cpr * BytesPerCluster;
        VolumeSerial = BinaryPrimitives.ReadUInt64LittleEndian(boot.AsSpan(0x48));
        if (BytesPerSector < 256 || BytesPerCluster <= 0 || RecordSize < 512 || RecordSize > 65536)
            throw new InvalidDataException("Boot sector NTFS không hợp lệ.");

        // Record 0 = $MFT itself: its $DATA describes where the MFT lives (it may be fragmented).
        var rec0 = new byte[RecordSize];
        ReadAligned(rec0, MftStartLcn * BytesPerCluster);
        if (!ApplyFixups(rec0)) throw new InvalidDataException("Bản ghi $MFT bị hỏng.");
        ParseMftDataRuns(rec0);
        if (_runs.Count == 0 || MftSize <= 0) throw new InvalidDataException("Không đọc được danh sách vùng dữ liệu của $MFT.");
    }

    public static MftReader OpenImage(string path) =>
        new(File.OpenHandle(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite), true);

    // ------------------------------------------------------------------
    // I/O
    // ------------------------------------------------------------------
    private void ReadExact(Span<byte> buffer, long offset)
    {
        var total = 0;
        while (total < buffer.Length)
        {
            var n = RandomAccess.Read(_volume, buffer[total..], offset + total);
            if (n <= 0) throw new EndOfStreamException($"Đọc ổ đĩa thất bại tại offset {offset + total}.");
            total += n;
        }
    }

    /// <summary>Reads a sector-aligned block (raw volume reads must be aligned).</summary>
    private void ReadAligned(Span<byte> dest, long offset)
    {
        var sector = BytesPerSector;
        var start = offset / sector * sector;
        var end = (offset + dest.Length + sector - 1) / sector * sector;
        if (start == offset && end == offset + dest.Length)
        {
            ReadExact(dest, offset);
            return;
        }
        var tmp = new byte[end - start];
        ReadExact(tmp, start);
        tmp.AsSpan((int)(offset - start), dest.Length).CopyTo(dest);
    }

    // ------------------------------------------------------------------
    // Data runs
    // ------------------------------------------------------------------
    private void ParseMftDataRuns(byte[] rec)
    {
        int off = BinaryPrimitives.ReadUInt16LittleEndian(rec.AsSpan(0x14));
        while (off + 16 <= rec.Length)
        {
            var type = BinaryPrimitives.ReadUInt32LittleEndian(rec.AsSpan(off));
            if (type == 0xFFFFFFFF) break;
            var len = (int)BinaryPrimitives.ReadUInt32LittleEndian(rec.AsSpan(off + 4));
            if (len <= 0 || off + len > rec.Length) break;
            if (type == 0x80 && rec[off + 8] != 0 && rec[off + 9] == 0)
            {
                MftSize = BinaryPrimitives.ReadInt64LittleEndian(rec.AsSpan(off + 48));
                var runsOff = BinaryPrimitives.ReadUInt16LittleEndian(rec.AsSpan(off + 32));
                _runs.AddRange(DecodeRuns(rec.AsSpan(off + runsOff, len - runsOff)));
                // Note: an extremely fragmented MFT may continue its runs in an extension record (rare).
                break;
            }
            off += len;
        }
    }

    /// <summary>Decodes a mapping-pairs array. Sparse runs get Lcn = -1.</summary>
    public static List<(long Lcn, long Clusters)> DecodeRuns(ReadOnlySpan<byte> s)
    {
        var list = new List<(long, long)>();
        long lcn = 0;
        var p = 0;
        while (p < s.Length && s[p] != 0)
        {
            var header = s[p++];
            var lenBytes = header & 0x0F;
            var offBytes = header >> 4;
            if (lenBytes == 0 || p + lenBytes + offBytes > s.Length) break;
            long length = 0;
            for (var k = 0; k < lenBytes; k++) length |= (long)s[p + k] << (8 * k);
            p += lenBytes;
            if (offBytes == 0)
            {
                list.Add((-1, length)); // sparse
                continue;
            }
            long delta = 0;
            for (var k = 0; k < offBytes; k++) delta |= (long)s[p + k] << (8 * k);
            if ((s[p + offBytes - 1] & 0x80) != 0) delta |= -1L << (8 * offBytes); // sign-extend
            p += offBytes;
            lcn += delta;
            list.Add((lcn, length));
        }
        return list;
    }

    // ------------------------------------------------------------------
    // Fixups
    // ------------------------------------------------------------------
    /// <summary>Applies the update sequence array. Returns false if the record is torn/corrupt.</summary>
    public static bool ApplyFixups(Span<byte> rec)
    {
        if (rec.Length < 48 || rec[0] != (byte)'F' || rec[1] != (byte)'I' || rec[2] != (byte)'L' || rec[3] != (byte)'E') return false;
        int usaOff = BinaryPrimitives.ReadUInt16LittleEndian(rec[4..]);
        int usaCount = BinaryPrimitives.ReadUInt16LittleEndian(rec[6..]);
        if (usaCount < 2 || usaOff + usaCount * 2 > rec.Length) return false;
        var usn = BinaryPrimitives.ReadUInt16LittleEndian(rec[usaOff..]);
        const int stride = 512;
        for (var i = 1; i < usaCount; i++)
        {
            var pos = i * stride - 2;
            if (pos + 2 > rec.Length) break;
            if (BinaryPrimitives.ReadUInt16LittleEndian(rec[pos..]) != usn) return false;
            rec[pos] = rec[usaOff + i * 2];
            rec[pos + 1] = rec[usaOff + i * 2 + 1];
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Record parsing
    // ------------------------------------------------------------------
    /// <summary>Parses the attributes of one record (already fixed up) into <paramref name="info"/> (merging, used for extension records).</summary>
    public static void ParseRecord(ReadOnlySpan<byte> rec, long recordNumber, MftRecordInfo info, bool isBase)
    {
        var flags = BinaryPrimitives.ReadUInt16LittleEndian(rec[0x16..]);
        if (isBase)
        {
            info.RecordNumber = recordNumber;
            info.InUse = (flags & 1) != 0;
            info.IsDirectory = (flags & 2) != 0;
            info.BaseRecord = (long)(BinaryPrimitives.ReadUInt64LittleEndian(rec[0x20..]) & 0xFFFFFFFFFFFF);
        }
        int off = BinaryPrimitives.ReadUInt16LittleEndian(rec[0x14..]);
        var used = (int)Math.Min(BinaryPrimitives.ReadUInt32LittleEndian(rec[0x18..]), (uint)rec.Length);
        while (off + 16 <= used)
        {
            var type = BinaryPrimitives.ReadUInt32LittleEndian(rec[off..]);
            if (type == 0xFFFFFFFF) break;
            var len = (int)BinaryPrimitives.ReadUInt32LittleEndian(rec[(off + 4)..]);
            if (len < 16 || off + len > used) break;
            var a = rec.Slice(off, len);
            var nonResident = a[8] != 0;
            var nameLen = a[9];

            if (!nonResident)
            {
                var vlen = (int)BinaryPrimitives.ReadUInt32LittleEndian(a[16..]);
                int voff = BinaryPrimitives.ReadUInt16LittleEndian(a[20..]);
                if (voff + vlen > a.Length) { off += len; continue; }
                var v = a.Slice(voff, vlen);
                switch (type)
                {
                    case 0x10 when v.Length >= 36:
                        info.Created = BinaryPrimitives.ReadInt64LittleEndian(v);
                        info.Modified = BinaryPrimitives.ReadInt64LittleEndian(v[8..]);
                        info.Accessed = BinaryPrimitives.ReadInt64LittleEndian(v[24..]);
                        info.Attributes = BinaryPrimitives.ReadUInt32LittleEndian(v[32..]);
                        info.HasStandardInfo = true;
                        break;
                    case 0x20:
                        ParseAttributeList(v, recordNumber, info);
                        break;
                    case 0x30 when v.Length >= 66:
                        var parent = (long)(BinaryPrimitives.ReadUInt64LittleEndian(v) & 0xFFFFFFFFFFFF);
                        int nlen = v[64];
                        var ns = v[65];
                        if (66 + nlen * 2 <= v.Length)
                        {
                            var name = MemoryMarshal.Cast<byte, char>(v.Slice(66, nlen * 2)).ToString();
                            info.Names.Add((parent, name, ns));
                        }
                        break;
                    case 0x80 when nameLen == 0:
                        info.DataSize = vlen;
                        info.DataAllocated = vlen;
                        break;
                }
            }
            else if (type == 0x80 && nameLen == 0 && a.Length >= 64)
            {
                var lowestVcn = BinaryPrimitives.ReadInt64LittleEndian(a[16..]);
                if (lowestVcn == 0)
                {
                    var attrFlags = BinaryPrimitives.ReadUInt16LittleEndian(a[12..]);
                    info.DataSize = BinaryPrimitives.ReadInt64LittleEndian(a[48..]);
                    var allocated = BinaryPrimitives.ReadInt64LittleEndian(a[40..]);
                    // Compressed/sparse: the "total allocated" field (offset 64) holds the size actually used on disk.
                    if ((attrFlags & 0x8001) != 0 && a.Length >= 72) allocated = BinaryPrimitives.ReadInt64LittleEndian(a[64..]);
                    info.DataAllocated = allocated;
                }
            }
            else if (type == 0x20 && nonResident)
            {
                // A non-resident attribute list is very rare (files with thousands of hard links) – handled when reading records one by one.
                info.AttributeListRecords.Add(-1);
            }
            off += len;
        }
    }

    private static void ParseAttributeList(ReadOnlySpan<byte> v, long self, MftRecordInfo info)
    {
        var p = 0;
        while (p + 26 <= v.Length)
        {
            int elen = BinaryPrimitives.ReadUInt16LittleEndian(v[(p + 4)..]);
            if (elen < 26) break;
            var rec = (long)(BinaryPrimitives.ReadUInt64LittleEndian(v[(p + 16)..]) & 0xFFFFFFFFFFFF);
            if (rec != self && !info.AttributeListRecords.Contains(rec)) info.AttributeListRecords.Add(rec);
            p += elen;
        }
    }

    // ------------------------------------------------------------------
    // Reading the whole MFT
    // ------------------------------------------------------------------
    /// <summary>
    /// Reads the whole MFT sequentially in large blocks; calls <paramref name="onRecord"/> for each valid record (already fixed up).
    /// </summary>
    public void ReadAll(RecordCallback onRecord, IProgress<long>? progress, CancellationToken ct)
    {
        const int chunkBytes = 4 * 1024 * 1024;
        var clustersPerChunk = Math.Max(1, chunkBytes / BytesPerCluster);
        var buffer = new byte[clustersPerChunk * BytesPerCluster];
        long recordNo = 0;
        var total = RecordCount;
        var carry = new byte[RecordSize]; // a record may straddle two runs when the cluster is smaller than the record
        var carryLen = 0;

        foreach (var (lcn, clusters) in _runs)
        {
            if (lcn < 0) { recordNo += clusters * BytesPerCluster / RecordSize; continue; }
            for (long c = 0; c < clusters; c += clustersPerChunk)
            {
                ct.ThrowIfCancellationRequested();
                var n = (int)Math.Min(clustersPerChunk, clusters - c);
                var span = buffer.AsSpan(0, n * BytesPerCluster);
                ReadExact(span, (lcn + c) * BytesPerCluster);
                var pos = 0;
                if (carryLen > 0)
                {
                    var need = RecordSize - carryLen;
                    span[..need].CopyTo(carry.AsSpan(carryLen));
                    pos = need;
                    carryLen = 0;
                    Process(carry, recordNo++, onRecord);
                }
                for (; pos + RecordSize <= span.Length && recordNo < total; pos += RecordSize)
                    Process(span.Slice(pos, RecordSize), recordNo++, onRecord);
                if (pos < span.Length && recordNo < total)
                {
                    carryLen = span.Length - pos;
                    span[pos..].CopyTo(carry);
                }
                progress?.Report(recordNo);
                if (recordNo >= total) return;
            }
        }
    }

    private static void Process(Span<byte> rec, long recordNo, RecordCallback onRecord)
    {
        if (!ApplyFixups(rec)) return;
        onRecord(recordNo, rec);
    }

    /// <summary>Reads 1 record (random access) – used for USN incremental updates.</summary>
    public byte[]? ReadRecordRaw(long recordNo)
    {
        if (recordNo < 0 || recordNo >= RecordCount) return null;
        var rec = new byte[RecordSize];
        var byteOffset = recordNo * RecordSize;
        var done = 0;
        long vcnByte = 0;
        foreach (var (lcn, clusters) in _runs)
        {
            var runBytes = clusters * BytesPerCluster;
            while (done < RecordSize && byteOffset + done >= vcnByte && byteOffset + done < vcnByte + runBytes)
            {
                var inRun = byteOffset + done - vcnByte;
                var n = (int)Math.Min(RecordSize - done, runBytes - inRun);
                if (lcn < 0) return null;
                ReadAligned(rec.AsSpan(done, n), lcn * BytesPerCluster + inRun);
                done += n;
            }
            if (done >= RecordSize) break;
            vcnByte += runBytes;
        }
        if (done < RecordSize || !ApplyFixups(rec)) return null;
        return rec;
    }

    /// <summary>Reads and fully parses a base record, including the extension records it lists in $ATTRIBUTE_LIST.</summary>
    public MftRecordInfo? ReadRecordFull(long recordNo)
    {
        var raw = ReadRecordRaw(recordNo);
        var info = new MftRecordInfo { RecordNumber = recordNo };
        if (raw == null) return info; // unused record / out of range
        ParseRecord(raw, recordNo, info, true);
        if (info.BaseRecord != 0) return null; // extension record: the caller re-reads the base record instead
        if (info.AttributeListRecords.Remove(-1))
        {
            // Non-resident $ATTRIBUTE_LIST (files with very many hard links/attributes): read its content from the volume.
            var list = ReadNonResidentAttribute(raw, 0x20);
            if (list != null)
            {
                var tmp = new MftRecordInfo();
                ParseAttributeListPublic(list, recordNo, tmp);
                foreach (var r in tmp.AttributeListRecords)
                    if (!info.AttributeListRecords.Contains(r)) info.AttributeListRecords.Add(r);
            }
        }
        foreach (var ext in info.AttributeListRecords.Where(r => r > 0).ToList())
        {
            var er = ReadRecordRaw(ext);
            if (er == null) continue;
            var baseRef = (long)(BinaryPrimitives.ReadUInt64LittleEndian(er.AsSpan(0x20)) & 0xFFFFFFFFFFFF);
            if (baseRef == recordNo) ParseRecord(er, ext, info, false);
        }
        return info;
    }

    private static void ParseAttributeListPublic(ReadOnlySpan<byte> v, long self, MftRecordInfo info) => ParseAttributeList(v, self, info);

    /// <summary>Reads the content of a non-resident attribute (by type, unnamed) of a record.</summary>
    private byte[]? ReadNonResidentAttribute(byte[] rec, uint wantedType)
    {
        int off = BinaryPrimitives.ReadUInt16LittleEndian(rec.AsSpan(0x14));
        while (off + 16 <= rec.Length)
        {
            var type = BinaryPrimitives.ReadUInt32LittleEndian(rec.AsSpan(off));
            if (type == 0xFFFFFFFF) break;
            var len = (int)BinaryPrimitives.ReadUInt32LittleEndian(rec.AsSpan(off + 4));
            if (len < 16 || off + len > rec.Length) break;
            if (type == wantedType && rec[off + 8] != 0 && len >= 64)
            {
                var realSize = BinaryPrimitives.ReadInt64LittleEndian(rec.AsSpan(off + 48));
                if (realSize <= 0 || realSize > 64 * 1024 * 1024) return null;
                int runsOff = BinaryPrimitives.ReadUInt16LittleEndian(rec.AsSpan(off + 32));
                var runs = DecodeRuns(rec.AsSpan(off + runsOff, len - runsOff));
                var data = new byte[realSize];
                long pos = 0;
                foreach (var (lcn, clusters) in runs)
                {
                    if (pos >= realSize) break;
                    var bytes = (int)Math.Min(clusters * BytesPerCluster, realSize - pos);
                    if (lcn >= 0)
                    {
                        var aligned = (bytes + BytesPerSector - 1) / BytesPerSector * BytesPerSector;
                        var tmp = new byte[aligned];
                        ReadExact(tmp, lcn * BytesPerCluster);
                        tmp.AsSpan(0, bytes).CopyTo(data.AsSpan((int)pos));
                    }
                    pos += bytes;
                }
                return data;
            }
            off += len;
        }
        return null;
    }

    public void Dispose()
    {
        if (_ownsHandle) _volume.Dispose();
    }
}
