using System.Collections.Concurrent;
using System.Diagnostics;
using System.IO.Enumeration;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Scanning;

public sealed class ScanOptions
{
    public required IReadOnlyList<string> Roots { get; init; }
    /// <summary>Background I/O mode: gentler on the machine but slower.</summary>
    public bool LowPriority { get; init; }
    /// <summary>Worker thread count per drive (null = automatic based on SSD/HDD).</summary>
    public int? WorkersPerDrive { get; init; }
}

public sealed record ScanProgress(long Files, long Directories, long Bytes, long Inaccessible, string CurrentPath, TimeSpan Elapsed);

public sealed class ScanResult
{
    public required FileIndex Index { get; init; }
    public TimeSpan Elapsed { get; init; }
    public long Files { get; init; }
    public long Directories { get; init; }
    public long InaccessibleDirectories { get; init; }
    public List<string> InaccessibleSamples { get; init; } = new();
    public Dictionary<string, string> DriveTypes { get; init; } = new();
}

/// <summary>
/// Parallel scanner: one thread pool per drive (SSD: many threads, HDD: 2 threads to avoid seek thrashing).
/// Uses FileSystemEnumerable (NtQueryDirectoryFile under the hood) with a 64 KB buffer, so attributes/size/timestamps
/// come back in the same system call without opening each file.
/// </summary>
public sealed class Scanner
{
    private readonly Classifier _classifier;

    public Scanner(Classifier classifier) => _classifier = classifier;

    private readonly record struct WorkItem(string Path, int Index, DirContext Context, bool IsDriveRoot);

    private struct RawEntry
    {
        public int NameStart;
        public int NameLength;
        public FileAttributes Attributes;
        public long Length;
        public long LastWrite;
        public long Created;
        public long LastAccess;
    }

    private sealed class Shared
    {
        public readonly FileIndex Index = new();
        public readonly object IndexLock = new();
        public long Files, Dirs, Bytes, Inaccessible;
        public volatile string CurrentPath = "";
        public readonly ConcurrentQueue<string> InaccessibleSamples = new();
    }

    private sealed class DrivePool
    {
        public readonly ConcurrentStack<WorkItem> Stack = new();
        public int Pending;
    }

    public Task<ScanResult> ScanAsync(ScanOptions options, IProgress<ScanProgress>? progress, CancellationToken ct) =>
        Task.Factory.StartNew(() => Scan(options, progress, ct), ct, TaskCreationOptions.LongRunning, TaskScheduler.Default);

    public ScanResult Scan(ScanOptions options, IProgress<ScanProgress>? progress, CancellationToken ct)
    {
        var sw = Stopwatch.StartNew();
        var shared = new Shared();
        var threads = new List<Thread>();
        var driveTypes = new Dictionary<string, string>();
        Exception? workerError = null;

        foreach (var rootRaw in options.Roots.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            var root = Path.GetFullPath(rootRaw);
            if (!Directory.Exists(root)) continue;
            var ctx = _classifier.ClassifyRoot(root);
            int rootIndex;
            var di = new DirectoryInfo(root);
            lock (shared.IndexLock)
            {
                rootIndex = shared.Index.Add(-1, root, EntryFlags.Directory, 0,
                    SafeTicks(() => di.LastWriteTimeUtc), SafeTicks(() => di.CreationTimeUtc), 0, ctx.Category, ctx.RuleId, FileKind.Other);
            }

            var seek = NativeMethods.HasSeekPenalty(root);
            driveTypes[root] = seek switch { true => "HDD", false => "SSD", _ => "Không rõ" };
            var workers = options.WorkersPerDrive ?? (seek == true ? 2 : Math.Clamp(Environment.ProcessorCount, 4, 16));

            var pool = new DrivePool();
            pool.Stack.Push(new WorkItem(root, rootIndex, ctx, true));
            pool.Pending = 1;
            for (var w = 0; w < workers; w++)
            {
                var t = new Thread(() =>
                {
                    try { WorkerLoop(pool, shared, options.LowPriority, ct); }
                    catch (OperationCanceledException) { }
                    catch (Exception ex) { workerError ??= ex; }
                })
                { IsBackground = true, Name = $"scan-{root}-{w}" };
                threads.Add(t);
            }
        }

        foreach (var t in threads) t.Start();

        while (threads.Any(t => t.IsAlive))
        {
            foreach (var t in threads) t.Join(200);
            progress?.Report(new ScanProgress(Interlocked.Read(ref shared.Files), Interlocked.Read(ref shared.Dirs),
                Interlocked.Read(ref shared.Bytes), Interlocked.Read(ref shared.Inaccessible), shared.CurrentPath, sw.Elapsed));
        }

        ct.ThrowIfCancellationRequested();
        if (workerError != null) throw new InvalidOperationException("Lỗi khi quét: " + workerError.Message, workerError);

        shared.Index.Complete();
        sw.Stop();
        progress?.Report(new ScanProgress(shared.Files, shared.Dirs, shared.Bytes, shared.Inaccessible, "Hoàn tất", sw.Elapsed));

        return new ScanResult
        {
            Index = shared.Index,
            Elapsed = sw.Elapsed,
            Files = shared.Files,
            Directories = shared.Dirs,
            InaccessibleDirectories = shared.Inaccessible,
            InaccessibleSamples = shared.InaccessibleSamples.Take(200).ToList(),
            DriveTypes = driveTypes,
        };
    }

    private static long SafeTicks(Func<DateTime> f)
    {
        try { return f().Ticks; } catch { return 0; }
    }

    private void WorkerLoop(DrivePool pool, Shared shared, bool lowPriority, CancellationToken ct)
    {
        if (lowPriority) NativeMethods.EnterBackgroundMode();
        try
        {
            var entries = new List<RawEntry>(256);
            var names = new char[64 * 1024];
            var children = new List<WorkItem>(64);
            var spin = new SpinWait();
            while (true)
            {
                ct.ThrowIfCancellationRequested();
                if (pool.Stack.TryPop(out var item))
                {
                    spin.Reset();
                    children.Clear();
                    ProcessDirectory(item, shared, entries, ref names, children);
                    if (children.Count > 0)
                    {
                        Interlocked.Add(ref pool.Pending, children.Count);
                        pool.Stack.PushRange(children.ToArray());
                    }
                    Interlocked.Decrement(ref pool.Pending);
                }
                else if (Volatile.Read(ref pool.Pending) == 0)
                {
                    return;
                }
                else
                {
                    if (spin.NextSpinWillYield) Thread.Sleep(1); else spin.SpinOnce();
                }
            }
        }
        finally
        {
            if (lowPriority) NativeMethods.LeaveBackgroundMode();
        }
    }

    private static readonly EnumerationOptions EnumOptions = new()
    {
        AttributesToSkip = 0,
        IgnoreInaccessible = false,
        RecurseSubdirectories = false,
        ReturnSpecialDirectories = false,
        BufferSize = 64 * 1024,
    };

    private void ProcessDirectory(WorkItem item, Shared shared, List<RawEntry> entries, ref char[] names, List<WorkItem> children)
    {
        entries.Clear();
        var namesLen = 0;
        var namesBuf = names;
        var inaccessible = false;
        shared.CurrentPath = item.Path;

        try
        {
            var enumerable = new FileSystemEnumerable<bool>(item.Path, (ref FileSystemEntry e) =>
            {
                var fn = e.FileName;
                if (namesLen + fn.Length > namesBuf.Length) Array.Resize(ref namesBuf, Math.Max(namesBuf.Length * 2, namesLen + fn.Length));
                fn.CopyTo(namesBuf.AsSpan(namesLen));
                entries.Add(new RawEntry
                {
                    NameStart = namesLen,
                    NameLength = fn.Length,
                    Attributes = e.Attributes,
                    Length = e.IsDirectory ? 0 : e.Length,
                    LastWrite = e.LastWriteTimeUtc.UtcTicks,
                    Created = e.CreationTimeUtc.UtcTicks,
                    LastAccess = e.LastAccessTimeUtc.UtcTicks,
                });
                namesLen += fn.Length;
                return true;
            }, EnumOptions);

            foreach (var _ in enumerable) { }
        }
        catch (UnauthorizedAccessException) { inaccessible = true; }
        catch (DirectoryNotFoundException) { inaccessible = true; }
        catch (IOException) { inaccessible = true; }
        names = namesBuf;

        if (inaccessible)
        {
            Interlocked.Increment(ref shared.Inaccessible);
            if (shared.InaccessibleSamples.Count < 200) shared.InaccessibleSamples.Enqueue(item.Path);
        }

        if (entries.Count == 0) return;

        // Classify outside the lock to reduce contention.
        var prepared = new (EntryFlags Flags, Category Cat, short Rule, FileKind Kind, DirContext? Ctx, string? Path)[entries.Count];
        long files = 0, dirs = 0, bytes = 0;
        for (var k = 0; k < entries.Count; k++)
        {
            var e = entries[k];
            var name = namesBuf.AsSpan(e.NameStart, e.NameLength);
            var flags = ToFlags(e.Attributes);
            if ((flags & EntryFlags.Directory) != 0)
            {
                dirs++;
                var childPath = Path.Join(item.Path, name);
                var ctx = _classifier.ClassifyDirectory(childPath, name, item.Context, item.IsDriveRoot);
                var skip = (flags & EntryFlags.ReparsePoint) != 0 || _classifier.ShouldSkipRecursion(name, item.IsDriveRoot);
                prepared[k] = (flags, ctx.Category, ctx.RuleId, FileKind.Other, skip ? null : ctx, skip ? null : childPath);
            }
            else
            {
                files++;
                if ((flags & EntryFlags.CloudPlaceholder) == 0) bytes += e.Length;
                var (cat, rule, kind) = _classifier.ClassifyFile(item.Path, name, e.Attributes, item.Context, item.IsDriveRoot);
                prepared[k] = (flags, cat, rule, kind, null, null);
            }
        }

        lock (shared.IndexLock)
        {
            for (var k = 0; k < entries.Count; k++)
            {
                var e = entries[k];
                var p = prepared[k];
                var idx = shared.Index.Add(item.Index, namesBuf.AsSpan(e.NameStart, e.NameLength), p.Flags, e.Length,
                    e.LastWrite, e.Created, e.LastAccess, p.Cat, p.Rule, p.Kind);
                if (p.Ctx is { } c && p.Path != null) children.Add(new WorkItem(p.Path, idx, c, false));
            }
        }

        Interlocked.Add(ref shared.Files, files);
        Interlocked.Add(ref shared.Dirs, dirs);
        Interlocked.Add(ref shared.Bytes, bytes);
    }

    private const FileAttributes RecallOnDataAccess = (FileAttributes)0x00400000;
    private const FileAttributes RecallOnOpen = (FileAttributes)0x00040000;

    private static EntryFlags ToFlags(FileAttributes a)
    {
        var f = EntryFlags.None;
        if ((a & FileAttributes.Directory) != 0) f |= EntryFlags.Directory;
        if ((a & FileAttributes.ReparsePoint) != 0) f |= EntryFlags.ReparsePoint;
        if ((a & (FileAttributes.Offline | RecallOnDataAccess | RecallOnOpen)) != 0) f |= EntryFlags.CloudPlaceholder;
        if ((a & FileAttributes.Hidden) != 0) f |= EntryFlags.Hidden;
        if ((a & FileAttributes.System) != 0) f |= EntryFlags.SystemAttribute;
        if ((a & FileAttributes.ReadOnly) != 0) f |= EntryFlags.ReadOnly;
        return f;
    }
}
