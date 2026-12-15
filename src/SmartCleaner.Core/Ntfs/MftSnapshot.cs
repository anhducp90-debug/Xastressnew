using System.Runtime.InteropServices;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Ntfs;

/// <summary>
/// Compact copy of the MFT (one slot per record number). Can be saved to disk so the next
/// scan only has to re-read the records the USN Journal reports as changed.
/// </summary>
public sealed class MftSnapshot
{
    private const uint Magic = 0x53434D46; // "FMCS"
    private const int Version = 1;
    private const long FileTimeToTicks = 504911232000000000L;

    public const int RootRecord = 5;
    private const byte FInUse = 1, FDir = 2, FHasName = 4;

    public ulong VolumeSerial { get; set; }
    public ulong JournalId { get; set; }
    public long NextUsn { get; set; }
    public int Capacity => _parent.Length;

    private int[] _parent = Array.Empty<int>();
    private byte[] _flags = Array.Empty<byte>();
    private uint[] _attr = Array.Empty<uint>();
    private long[] _size = Array.Empty<long>();
    private long[] _created = Array.Empty<long>();
    private long[] _modified = Array.Empty<long>();
    private long[] _accessed = Array.Empty<long>();
    private int[] _nameStart = Array.Empty<int>();
    private ushort[] _nameLen = Array.Empty<ushort>();
    private char[] _names = new char[1 << 16];
    private int _namesLen;
    private readonly Dictionary<int, List<(int Parent, string Name)>> _links = new();

    public int InUseCount { get; private set; }
    public int HardLinkCount => _links.Values.Sum(l => l.Count);

    public void EnsureCapacity(long records)
    {
        if (records <= _parent.Length) return;
        var n = (int)Math.Min(int.MaxValue - 64, Math.Max(records, _parent.Length * 3L / 2));
        Array.Resize(ref _parent, n);
        Array.Resize(ref _flags, n);
        Array.Resize(ref _attr, n);
        Array.Resize(ref _size, n);
        Array.Resize(ref _created, n);
        Array.Resize(ref _modified, n);
        Array.Resize(ref _accessed, n);
        Array.Resize(ref _nameStart, n);
        Array.Resize(ref _nameLen, n);
    }

    // ------------------------------------------------------------------
    // Building from the MFT
    // ------------------------------------------------------------------
    public static MftSnapshot FromReader(MftReader reader, IProgress<double>? progress, CancellationToken ct)
    {
        var snap = new MftSnapshot { VolumeSerial = reader.VolumeSerial };
        snap.EnsureCapacity(reader.RecordCount);
        var info = new MftRecordInfo();
        var total = Math.Max(1, reader.RecordCount);
        reader.ReadAll((no, rec) =>
        {
            info.Reset();
            MftReader.ParseRecord(rec, no, info, true);
            if (!info.InUse) return;
            if (info.BaseRecord != 0)
            {
                // Extension record: merge its names/$DATA into the base record.
                if (info.BaseRecord < snap.Capacity) snap.Merge((int)info.BaseRecord, info, isBase: false);
            }
            else
            {
                snap.Merge((int)no, info, isBase: true);
            }
        }, progress == null ? null : new Progress<long>(n => progress.Report((double)n / total)), ct);
        snap.InUseCount = snap._flags.Count(f => (f & FInUse) != 0);
        return snap;
    }

    private void Merge(int rec, MftRecordInfo info, bool isBase)
    {
        if (isBase)
        {
            var f = (byte)(_flags[rec] & FHasName);
            f |= FInUse;
            if (info.IsDirectory) f |= FDir;
            _flags[rec] = f;
            if (info.HasStandardInfo)
            {
                _attr[rec] = info.Attributes;
                _created[rec] = ToTicks(info.Created);
                _modified[rec] = ToTicks(info.Modified);
                _accessed[rec] = ToTicks(info.Accessed);
            }
        }
        if (info.DataSize >= 0)
        {
            const uint sparse = 0x200, compressed = 0x800;
            // Sparse/compressed: count the size actually used on disk.
            _size[rec] = (info.Attributes & (sparse | compressed)) != 0 && info.DataAllocated > 0 ? info.DataAllocated : info.DataSize;
            if (!isBase && (_attr[rec] & (sparse | compressed)) != 0 && info.DataAllocated > 0) _size[rec] = info.DataAllocated;
        }
        foreach (var (parent, name, ns) in info.Names)
        {
            if (ns == 2) continue; // DOS 8.3 name – always has a matching Win32 name
            AddName(rec, (int)parent, name);
        }
    }

    private void AddName(int rec, int parent, string name)
    {
        if ((_flags[rec] & FHasName) == 0)
        {
            if (_namesLen + name.Length > _names.Length) Array.Resize(ref _names, Math.Max(_names.Length * 2, _namesLen + name.Length));
            name.AsSpan().CopyTo(_names.AsSpan(_namesLen));
            _nameStart[rec] = _namesLen;
            _nameLen[rec] = (ushort)name.Length;
            _namesLen += name.Length;
            _parent[rec] = parent;
            _flags[rec] |= FHasName;
            return;
        }
        if (_parent[rec] == parent && NameOf(rec).SequenceEqual(name)) return;
        if (!_links.TryGetValue(rec, out var list)) _links[rec] = list = new List<(int, string)>(1);
        if (!list.Contains((parent, name))) list.Add((parent, name));
    }

    private ReadOnlySpan<char> NameOf(int rec) => _names.AsSpan(_nameStart[rec], _nameLen[rec]);

    private static long ToTicks(long fileTime) => fileTime <= 0 ? 0 : fileTime + FileTimeToTicks;

    // ------------------------------------------------------------------
    // Incremental update (USN)
    // ------------------------------------------------------------------
    public void Replace(MftRecordInfo info)
    {
        var rec = (int)info.RecordNumber;
        EnsureCapacity(rec + 1);
        Clear(rec);
        if (!info.InUse) return;
        Merge(rec, info, isBase: true);
    }

    public void Clear(int rec)
    {
        if (rec >= Capacity) return;
        _flags[rec] = 0;
        _size[rec] = 0;
        _attr[rec] = 0;
        _links.Remove(rec);
    }

    public void RecountInUse() => InUseCount = _flags.Count(f => (f & FInUse) != 0);

    // ------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------
    public void Save(string path)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        var tmp = path + ".tmp";
        using (var fs = new FileStream(tmp, FileMode.Create, FileAccess.Write, FileShare.None, 1 << 20))
        using (var w = new BinaryWriter(fs))
        {
            w.Write(Magic);
            w.Write(Version);
            w.Write(VolumeSerial);
            w.Write(JournalId);
            w.Write(NextUsn);
            w.Write(Capacity);
            w.Write(_namesLen);
            WriteArray(w, _parent);
            WriteArray(w, _flags);
            WriteArray(w, _attr);
            WriteArray(w, _size);
            WriteArray(w, _created);
            WriteArray(w, _modified);
            WriteArray(w, _accessed);
            WriteArray(w, _nameStart);
            WriteArray(w, _nameLen);
            w.Write(MemoryMarshal.AsBytes(_names.AsSpan(0, _namesLen)));
            w.Write(_links.Count);
            foreach (var (rec, list) in _links)
            {
                w.Write(rec);
                w.Write(list.Count);
                foreach (var (p, n) in list) { w.Write(p); w.Write(n); }
            }
        }
        File.Move(tmp, path, true);
    }

    public static MftSnapshot? TryLoad(string path)
    {
        try
        {
            if (!File.Exists(path)) return null;
            using var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read, 1 << 20);
            using var r = new BinaryReader(fs);
            if (r.ReadUInt32() != Magic || r.ReadInt32() != Version) return null;
            var s = new MftSnapshot
            {
                VolumeSerial = r.ReadUInt64(),
                JournalId = r.ReadUInt64(),
                NextUsn = r.ReadInt64(),
            };
            var cap = r.ReadInt32();
            var namesLen = r.ReadInt32();
            s.EnsureCapacity(cap);
            ReadArray(r, s._parent, cap);
            ReadArray(r, s._flags, cap);
            ReadArray(r, s._attr, cap);
            ReadArray(r, s._size, cap);
            ReadArray(r, s._created, cap);
            ReadArray(r, s._modified, cap);
            ReadArray(r, s._accessed, cap);
            ReadArray(r, s._nameStart, cap);
            ReadArray(r, s._nameLen, cap);
            s._names = new char[Math.Max(namesLen, 16)];
            ReadArray(r, s._names, namesLen);
            s._namesLen = namesLen;
            var linkCount = r.ReadInt32();
            for (var k = 0; k < linkCount; k++)
            {
                var rec = r.ReadInt32();
                var n = r.ReadInt32();
                var list = new List<(int, string)>(n);
                for (var j = 0; j < n; j++) list.Add((r.ReadInt32(), r.ReadString()));
                s._links[rec] = list;
            }
            s.RecountInUse();
            return s;
        }
        catch
        {
            return null;
        }
    }

    private static void WriteArray<T>(BinaryWriter w, T[] a) where T : unmanaged => w.Write(MemoryMarshal.AsBytes(a.AsSpan()));

    private static void ReadArray<T>(BinaryReader r, T[] a, int count) where T : unmanaged
    {
        var bytes = MemoryMarshal.AsBytes(a.AsSpan(0, count));
        var read = 0;
        while (read < bytes.Length)
        {
            var n = r.Read(bytes[read..]);
            if (n <= 0) throw new EndOfStreamException();
            read += n;
        }
    }

    // ------------------------------------------------------------------
    // Converting into a FileIndex
    // ------------------------------------------------------------------
    public sealed record BuildStats(long Files, long Directories, long Bytes, long HardLinks);

    /// <summary>
    /// Builds the tree (depth-first, parent before child) into <paramref name="index"/> under <paramref name="indexLock"/>.
    /// Hard links: the size is counted once on the first name; the other names get size 0 + the HardLink flag.
    /// </summary>
    public BuildStats BuildIndex(FileIndex index, object indexLock, string rootPath, Classifier classifier, CancellationToken ct)
    {
        var cap = Capacity;
        // Name entries: e < cap => primary name of record e; e >= cap => hard-link entry.
        var linkEntries = new List<(int Rec, int Parent, string Name)>();
        foreach (var (rec, list) in _links)
            if (rec < cap && (_flags[rec] & FInUse) != 0)
                foreach (var (p, n) in list) linkEntries.Add((rec, p, n));

        var head = new int[cap];
        Array.Fill(head, -1);
        var next = new int[cap + linkEntries.Count];
        for (var rec = cap - 1; rec >= 0; rec--)
        {
            if ((_flags[rec] & (FInUse | FHasName)) != (FInUse | FHasName) || rec == RootRecord) continue;
            var p = _parent[rec];
            if (p < 0 || p >= cap || p == rec) continue;
            next[rec] = head[p];
            head[p] = rec;
        }
        for (var k = linkEntries.Count - 1; k >= 0; k--)
        {
            var p = linkEntries[k].Parent;
            if (p < 0 || p >= cap) continue;
            next[cap + k] = head[p];
            head[p] = cap + k;
        }

        var rootCtx = classifier.ClassifyRoot(rootPath);
        int rootIdx;
        lock (indexLock)
        {
            rootIdx = index.Add(-1, rootPath, EntryFlags.Directory, 0, _modified[RootRecord], _created[RootRecord], _accessed[RootRecord],
                rootCtx.Category, rootCtx.RuleId, FileKind.Other);
        }

        long files = 0, dirs = 0, bytes = 0, links = 0;
        var stack = new Stack<(int Rec, int Idx, string Path, DirContext Ctx, bool IsRoot)>();
        stack.Push((RootRecord, rootIdx, rootPath, rootCtx, true));
        var visited = new bool[cap];
        visited[RootRecord] = true;
        var batch = new List<(int Entry, int Rec, string Name, EntryFlags Flags, long Size, Category Cat, short Rule, FileKind Kind, DirContext? Ctx, string? ChildPath)>();
        var sep = Path.DirectorySeparatorChar;

        while (stack.Count > 0)
        {
            ct.ThrowIfCancellationRequested();
            var (dirRec, dirIdx, dirPath, ctx, isRoot) = stack.Pop();
            batch.Clear();
            for (var e = head[dirRec]; e >= 0; e = next[e])
            {
                var isLink = e >= cap;
                var rec = isLink ? linkEntries[e - cap].Rec : e;
                var name = isLink ? linkEntries[e - cap].Name : new string(NameOf(rec));
                var attrs = (FileAttributes)_attr[rec];
                var flags = ToFlags(attrs, (_flags[rec] & FDir) != 0);
                if (isLink) flags |= EntryFlags.HardLink;

                if ((flags & EntryFlags.Directory) != 0)
                {
                    if (isLink || visited[rec]) continue; // directories cannot have hard links; guard against cycles
                    visited[rec] = true;
                    var childPath = dirPath.Length > 0 && dirPath[^1] == sep ? dirPath + name : dirPath + sep + name;
                    var cctx = classifier.ClassifyDirectory(childPath, name, ctx, isRoot);
                    if (isRoot && rec < 24 && name.StartsWith('$')) cctx = cctx with { Category = Category.Protected };
                    batch.Add((e, rec, name, flags, 0, cctx.Category, cctx.RuleId, FileKind.Other, cctx, childPath));
                    dirs++;
                }
                else
                {
                    var (cat, rule, kind) = classifier.ClassifyFile(dirPath, name, attrs, ctx, isRoot);
                    if (isRoot && rec < 24 && name.StartsWith('$')) { cat = Category.Protected; kind = FileKind.System; }
                    var size = isLink ? 0 : _size[rec];
                    if (isLink) links++;
                    files++;
                    if ((flags & EntryFlags.CloudPlaceholder) == 0) bytes += size;
                    batch.Add((e, rec, name, flags, size, cat, rule, kind, null, null));
                }
            }
            if (batch.Count == 0) continue;
            lock (indexLock)
            {
                foreach (var b in batch)
                {
                    var idx = index.Add(dirIdx, b.Name, b.Flags, b.Size, _modified[b.Rec], _created[b.Rec], _accessed[b.Rec], b.Cat, b.Rule, b.Kind);
                    if (b.Ctx is { } c && (b.Flags & EntryFlags.ReparsePoint) == 0) stack.Push((b.Rec, idx, b.ChildPath!, c, false));
                }
            }
        }
        return new BuildStats(files, dirs, bytes, links);
    }

    private const FileAttributes RecallOnDataAccess = (FileAttributes)0x00400000;
    private const FileAttributes RecallOnOpen = (FileAttributes)0x00040000;

    private static EntryFlags ToFlags(FileAttributes a, bool isDir)
    {
        var f = EntryFlags.None;
        if (isDir) f |= EntryFlags.Directory;
        if ((a & FileAttributes.ReparsePoint) != 0) f |= EntryFlags.ReparsePoint;
        if ((a & (FileAttributes.Offline | RecallOnDataAccess | RecallOnOpen)) != 0) f |= EntryFlags.CloudPlaceholder;
        if ((a & FileAttributes.Hidden) != 0) f |= EntryFlags.Hidden;
        if ((a & FileAttributes.System) != 0) f |= EntryFlags.SystemAttribute;
        if ((a & FileAttributes.ReadOnly) != 0) f |= EntryFlags.ReadOnly;
        return f;
    }
}
