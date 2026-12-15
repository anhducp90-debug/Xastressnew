using System.Runtime.CompilerServices;

namespace SmartCleaner.Core.Indexing;

/// <summary>
/// Compact in-memory index of the file system, stored as struct-of-arrays.
/// Each node keeps only the index of its parent and a slice of a shared name pool,
/// so full paths are rebuilt only on demand (~70 bytes/node, names included).
/// Writing must be serialized by the caller (the scanner holds a lock); reading
/// after <see cref="Complete"/> is thread-safe.
/// </summary>
public sealed class FileIndex
{
    private const int InitialCapacity = 1 << 15;

    private int _count;
    private int[] _parent = new int[InitialCapacity];
    private int[] _nameStart = new int[InitialCapacity];
    private ushort[] _nameLen = new ushort[InitialCapacity];
    private long[] _size = new long[InitialCapacity];
    private long[] _lastWrite = new long[InitialCapacity];
    private long[] _created = new long[InitialCapacity];
    private long[] _lastAccess = new long[InitialCapacity];
    private long[] _lastUsed = new long[InitialCapacity];
    private byte[] _flags = new byte[InitialCapacity];
    private byte[] _category = new byte[InitialCapacity];
    private byte[] _kind = new byte[InitialCapacity];
    private byte[] _usedSource = new byte[InitialCapacity];
    private short[] _rule = new short[InitialCapacity];
    private int[] _firstChild = Array.Empty<int>();
    private int[] _nextSibling = Array.Empty<int>();

    private char[] _names = new char[1 << 20];
    private int _namesLength;

    private readonly List<int> _roots = new();

    public int Count => _count;
    public IReadOnlyList<int> Roots => _roots;
    public bool IsComplete { get; private set; }

    public int Add(int parent, ReadOnlySpan<char> name, EntryFlags flags, long size,
        long lastWriteUtcTicks, long createdUtcTicks, long lastAccessUtcTicks,
        Category category, short ruleId, FileKind kind)
    {
        if (IsComplete) throw new InvalidOperationException("Index is already complete.");
        if (_count == _parent.Length) Grow();
        if (name.Length > ushort.MaxValue) name = name[..ushort.MaxValue];
        if (_namesLength + name.Length > _names.Length)
        {
            var newSize = Math.Max(_names.Length * 2, _namesLength + name.Length);
            Array.Resize(ref _names, newSize);
        }

        name.CopyTo(_names.AsSpan(_namesLength));
        var i = _count++;
        _parent[i] = parent;
        _nameStart[i] = _namesLength;
        _nameLen[i] = (ushort)name.Length;
        _namesLength += name.Length;
        _size[i] = (flags & EntryFlags.Directory) != 0 ? 0 : size;
        _lastWrite[i] = lastWriteUtcTicks;
        _created[i] = createdUtcTicks;
        _lastAccess[i] = lastAccessUtcTicks;
        _lastUsed[i] = Math.Max(lastWriteUtcTicks, createdUtcTicks);
        _usedSource[i] = (byte)(createdUtcTicks > lastWriteUtcTicks ? LastUsedSource.Created : LastUsedSource.Modified);
        _flags[i] = (byte)flags;
        _category[i] = (byte)category;
        _kind[i] = (byte)kind;
        _rule[i] = ruleId;
        if (parent < 0) _roots.Add(i);
        return i;
    }

    private void Grow()
    {
        var n = _parent.Length * 2;
        Array.Resize(ref _parent, n);
        Array.Resize(ref _nameStart, n);
        Array.Resize(ref _nameLen, n);
        Array.Resize(ref _size, n);
        Array.Resize(ref _lastWrite, n);
        Array.Resize(ref _created, n);
        Array.Resize(ref _lastAccess, n);
        Array.Resize(ref _lastUsed, n);
        Array.Resize(ref _flags, n);
        Array.Resize(ref _category, n);
        Array.Resize(ref _kind, n);
        Array.Resize(ref _usedSource, n);
        Array.Resize(ref _rule, n);
    }

    /// <summary>Aggregates directory sizes bottom-up and builds the child lists. Called once after scanning.</summary>
    public void Complete()
    {
        if (IsComplete) return;
        // Trim excess capacity to free memory.
        TrimTo(_count);
        _firstChild = new int[_count];
        _nextSibling = new int[_count];
        Array.Fill(_firstChild, -1);
        Array.Fill(_nextSibling, -1);

        // A child is always added after its parent => iterating backwards aggregates sizes correctly.
        for (var i = _count - 1; i >= 0; i--)
        {
            var p = _parent[i];
            if (p < 0) continue;
            if ((_flags[i] & (byte)EntryFlags.CloudPlaceholder) == 0)
                _size[p] += _size[i];
            _nextSibling[i] = _firstChild[p];
            _firstChild[p] = i;
        }
        IsComplete = true;
    }

    private void TrimTo(int n)
    {
        Array.Resize(ref _parent, n);
        Array.Resize(ref _nameStart, n);
        Array.Resize(ref _nameLen, n);
        Array.Resize(ref _size, n);
        Array.Resize(ref _lastWrite, n);
        Array.Resize(ref _created, n);
        Array.Resize(ref _lastAccess, n);
        Array.Resize(ref _lastUsed, n);
        Array.Resize(ref _flags, n);
        Array.Resize(ref _category, n);
        Array.Resize(ref _kind, n);
        Array.Resize(ref _usedSource, n);
        Array.Resize(ref _rule, n);
        Array.Resize(ref _names, _namesLength);
    }

    [MethodImpl(MethodImplOptions.AggressiveInlining)] public int Parent(int i) => _parent[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public ReadOnlySpan<char> NameSpan(int i) => _names.AsSpan(_nameStart[i], _nameLen[i]);
    public string Name(int i) => new(NameSpan(i));
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public long Size(int i) => _size[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public long LastWriteTicks(int i) => _lastWrite[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public long CreatedTicks(int i) => _created[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public long LastAccessTicks(int i) => _lastAccess[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public long LastUsedTicks(int i) => _lastUsed[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public LastUsedSource UsedSource(int i) => (LastUsedSource)_usedSource[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public EntryFlags Flags(int i) => (EntryFlags)_flags[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public bool IsDirectory(int i) => (_flags[i] & (byte)EntryFlags.Directory) != 0;
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public Category Category(int i) => (Category)_category[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public FileKind Kind(int i) => (FileKind)_kind[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public short RuleId(int i) => _rule[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public int FirstChild(int i) => _firstChild[i];
    [MethodImpl(MethodImplOptions.AggressiveInlining)] public int NextSibling(int i) => _nextSibling[i];

    public void SetLastUsed(int i, long ticks, LastUsedSource source)
    {
        _lastUsed[i] = ticks;
        _usedSource[i] = (byte)source;
    }

    public IEnumerable<int> Children(int i)
    {
        for (var c = _firstChild[i]; c >= 0; c = _nextSibling[c]) yield return c;
    }

    /// <summary>Rebuilds the full path by walking the parent chain.</summary>
    public string FullPath(int i)
    {
        var chain = new List<int>(16);
        var len = 0;
        for (var c = i; c >= 0; c = _parent[c])
        {
            chain.Add(c);
            len += _nameLen[c] + 1;
        }

        var buffer = len <= 1024 ? stackalloc char[len] : new char[len];
        var pos = 0;
        for (var d = chain.Count - 1; d >= 0; d--)
        {
            var name = NameSpan(chain[d]);
            if (pos > 0 && buffer[pos - 1] != Path.DirectorySeparatorChar && buffer[pos - 1] != Path.AltDirectorySeparatorChar)
                buffer[pos++] = Path.DirectorySeparatorChar;
            name.CopyTo(buffer[pos..]);
            pos += name.Length;
        }
        return new string(buffer[..pos]);
    }

    /// <summary>Finds a node by its full path (case-insensitive). Returns -1 if not found.</summary>
    public int FindByPath(string fullPath)
    {
        if (!IsComplete || string.IsNullOrEmpty(fullPath)) return -1;
        foreach (var root in _roots)
        {
            var rootName = NameSpan(root);
            var trimmedRoot = rootName.TrimEnd(Path.DirectorySeparatorChar).TrimEnd(Path.AltDirectorySeparatorChar);
            if (!fullPath.AsSpan().StartsWith(trimmedRoot, StringComparison.OrdinalIgnoreCase)) continue;
            var rest = fullPath.AsSpan(trimmedRoot.Length);
            if (rest.Length > 0 && rest[0] != Path.DirectorySeparatorChar && rest[0] != Path.AltDirectorySeparatorChar) continue;

            var current = root;
            var ok = true;
            foreach (var segRange in SplitSegments(rest))
            {
                var seg = rest[segRange];
                var found = -1;
                for (var c = _firstChild[current]; c >= 0; c = _nextSibling[c])
                {
                    if (NameSpan(c).Equals(seg, StringComparison.OrdinalIgnoreCase)) { found = c; break; }
                }
                if (found < 0) { ok = false; break; }
                current = found;
            }
            if (ok) return current;
        }
        return -1;
    }

    private static List<Range> SplitSegments(ReadOnlySpan<char> path)
    {
        var result = new List<Range>();
        var start = -1;
        for (var k = 0; k <= path.Length; k++)
        {
            var isSep = k == path.Length || path[k] == '\\' || path[k] == '/';
            if (isSep)
            {
                if (start >= 0) result.Add(new Range(start, k));
                start = -1;
            }
            else if (start < 0) start = k;
        }
        return result;
    }

    /// <summary>Is <paramref name="ancestor"/> an ancestor (or the node itself) of <paramref name="i"/>?</summary>
    public bool IsUnder(int i, int ancestor)
    {
        for (var c = i; c >= 0; c = _parent[c]) if (c == ancestor) return true;
        return false;
    }

    /// <summary>Iterates over every descendant (depth-first, iterative).</summary>
    public IEnumerable<int> Descendants(int i)
    {
        var stack = new Stack<int>();
        for (var c = _firstChild[i]; c >= 0; c = _nextSibling[c]) stack.Push(c);
        while (stack.Count > 0)
        {
            var n = stack.Pop();
            yield return n;
            for (var c = _firstChild[n]; c >= 0; c = _nextSibling[c]) stack.Push(c);
        }
    }

    /// <summary>Approximate memory footprint of the index (bytes).</summary>
    public long EstimatedMemoryBytes =>
        (long)_parent.Length * (4 + 4 + 2 + 8 * 5 + 1 * 4 + 2 + 4 + 4) + (long)_names.Length * 2;
}
