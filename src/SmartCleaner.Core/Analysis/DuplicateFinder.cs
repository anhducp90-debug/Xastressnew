using System.Buffers;
using System.Collections.Concurrent;
using System.IO.Hashing;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Analysis;

public sealed class DuplicateGroup
{
    public long FileSize { get; init; }
    public List<int> Files { get; init; } = new();
    public long WastedBytes => FileSize * (Files.Count - 1);
}

public sealed record DuplicateProgress(string Stage, int Done, int Total);

/// <summary>
/// Duplicate detection in 3 stages to minimize I/O:
/// (1) group by size (no I/O), (2) XxHash64 of the first and last 16 KB, (3) full XxHash128.
/// </summary>
public static class DuplicateFinder
{
    private const int PartialBlock = 16 * 1024;

    public static Task<List<DuplicateGroup>> FindAsync(FileIndex index, IEnumerable<int> candidates, long minSize,
        IProgress<DuplicateProgress>? progress, CancellationToken ct) =>
        Task.Run(() => Find(index, candidates, minSize, progress, ct), ct);

    public static List<DuplicateGroup> Find(FileIndex index, IEnumerable<int> candidates, long minSize,
        IProgress<DuplicateProgress>? progress, CancellationToken ct)
    {
        var bySize = new Dictionary<long, List<int>>();
        foreach (var i in candidates)
        {
            if (index.IsDirectory(i)) continue;
            if ((index.Flags(i) & (EntryFlags.CloudPlaceholder | EntryFlags.ReparsePoint)) != 0) continue;
            var s = index.Size(i);
            if (s < minSize) continue;
            if (!bySize.TryGetValue(s, out var l)) bySize[s] = l = new List<int>(2);
            l.Add(i);
        }

        var sizeGroups = bySize.Values.Where(l => l.Count > 1).ToList();
        var total = sizeGroups.Sum(g => g.Count);
        var done = 0;
        progress?.Report(new DuplicateProgress("So sánh nhanh (đầu/cuối tệp)", 0, total));

        // Stage 2: partial hash.
        var partialGroups = new ConcurrentBag<List<int>>();
        Parallel.ForEach(sizeGroups, new ParallelOptions { MaxDegreeOfParallelism = 4, CancellationToken = ct }, group =>
        {
            var byHash = new Dictionary<ulong, List<int>>();
            foreach (var i in group)
            {
                var h = PartialHash(index.FullPath(i), index.Size(i));
                var n = Interlocked.Increment(ref done);
                if (n % 50 == 0) progress?.Report(new DuplicateProgress("So sánh nhanh (đầu/cuối tệp)", n, total));
                if (h == null) continue;
                if (!byHash.TryGetValue(h.Value, out var l)) byHash[h.Value] = l = new List<int>(2);
                l.Add(i);
            }
            foreach (var l in byHash.Values) if (l.Count > 1) partialGroups.Add(l);
        });

        // Stage 3: full hash.
        var finalGroups = new ConcurrentBag<DuplicateGroup>();
        var stage3 = partialGroups.ToList();
        total = stage3.Sum(g => g.Count);
        done = 0;
        Parallel.ForEach(stage3, new ParallelOptions { MaxDegreeOfParallelism = 4, CancellationToken = ct }, group =>
        {
            var byHash = new Dictionary<UInt128, List<int>>();
            foreach (var i in group)
            {
                ct.ThrowIfCancellationRequested();
                var h = FullHash(index.FullPath(i), ct);
                var n = Interlocked.Increment(ref done);
                if (n % 10 == 0) progress?.Report(new DuplicateProgress("So sánh toàn bộ nội dung", n, total));
                if (h == null) continue;
                if (!byHash.TryGetValue(h.Value, out var l)) byHash[h.Value] = l = new List<int>(2);
                l.Add(i);
            }
            foreach (var l in byHash.Values)
                if (l.Count > 1) finalGroups.Add(new DuplicateGroup { FileSize = index.Size(l[0]), Files = l });
        });

        progress?.Report(new DuplicateProgress("Hoàn tất", total, total));
        return finalGroups.OrderByDescending(g => g.WastedBytes).ToList();
    }

    private static ulong? PartialHash(string path, long size)
    {
        try
        {
            using var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete, 1, FileOptions.None);
            var hasher = new XxHash64();
            var buf = ArrayPool<byte>.Shared.Rent(PartialBlock);
            try
            {
                var n = fs.Read(buf, 0, PartialBlock);
                hasher.Append(buf.AsSpan(0, n));
                if (size > PartialBlock * 2)
                {
                    fs.Seek(-PartialBlock, SeekOrigin.End);
                    n = fs.Read(buf, 0, PartialBlock);
                    hasher.Append(buf.AsSpan(0, n));
                }
            }
            finally { ArrayPool<byte>.Shared.Return(buf); }
            return hasher.GetCurrentHashAsUInt64();
        }
        catch { return null; }
    }

    private static UInt128? FullHash(string path, CancellationToken ct)
    {
        try
        {
            using var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete, 1, FileOptions.SequentialScan);
            var hasher = new XxHash128();
            var buf = ArrayPool<byte>.Shared.Rent(1 << 20);
            try
            {
                int n;
                while ((n = fs.Read(buf, 0, buf.Length)) > 0)
                {
                    ct.ThrowIfCancellationRequested();
                    hasher.Append(buf.AsSpan(0, n));
                }
            }
            finally { ArrayPool<byte>.Shared.Return(buf); }
            return hasher.GetCurrentHashAsUInt128();
        }
        catch (OperationCanceledException) { throw; }
        catch { return null; }
    }
}
