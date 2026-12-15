using System.Collections.Concurrent;
using System.Diagnostics;
using System.IO.Enumeration;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Ntfs;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Scanning;

public sealed class ScanOptions
{
    public required IReadOnlyList<string> Roots { get; init; }
    /// <summary>Background I/O mode: gentler on the machine but slower.</summary>
    public bool LowPriority { get; init; }
    /// <summary>Worker thread count per drive (null = automatic based on SSD/HDD).</summary>
    public int? WorkersPerDrive { get; init; }
    /// <summary>Read the NTFS MFT directly (requires Admin); automatically falls back to directory enumeration.</summary>
    public bool UseMft { get; init; } = true;
    /// <summary>Use the saved snapshot + USN Journal to update only what changed.</summary>
    public bool UseUsnCache { get; init; } = true;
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
    /// <summary>Scan method used for each drive (MFT, MFT+USN, directory enumeration…).</summary>
    public Dictionary<string, string> Methods { get; init; } = new();
    public long HardLinks { get; init; }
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
        public long HardLinks;
        public readonly ConcurrentDictionary<string, string> Methods = new();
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
            var seek = NativeMethods.HasSeekPenalty(root);
            driveTypes[root] = seek switch { true => "HDD", false => "SSD", _ => "Không rõ" };
            var workers = options.WorkersPerDrive ?? (seek == true ? 2 : Math.Clamp(Environment.ProcessorCount, 4, 16));

            var mftReason = options.UseMft ? MftScanService.WhyNotSupported(root) : "đã tắt";
            if (mftReason == null)
            {
                var t = new Thread(() =>
                {
                    try { ScanRootWithMft(root, workers, shared, options, ct); }
                    catch (OperationCanceledException) { }
                    catch (Exception ex) { workerError ??= ex; }
                }) { IsBackground = true, Name = $"mft-{root}" };
                threads.Add(t);
            }
            else
            {
                shared.Methods[root] = $"Duyệt thư mục ({mftReason})";
                threads.AddRange(CreateEnumerationPool(root, workers, shared, options, ct, ex => workerError ??= ex));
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
            Methods = new Dictionary<string, string>(shared.Methods),
            HardLinks = shared.HardLinks,
        };
    }

    /// <summary>Adds the root node and creates the worker threads that enumerate the directory tree (not started yet).</summary>
    private List<Thread> CreateEnumerationPool(string root, int workers, Shared shared, ScanOptions options, CancellationToken ct, Action<Exception> onError)
    {
        var ctx = _classifier.ClassifyRoot(root);
        var di = new DirectoryInfo(root);
        int rootIndex;
        lock (shared.IndexLock)
        {
            rootIndex = shared.Index.Add(-1, root, EntryFlags.Directory, 0,
                SafeTicks(() => di.LastWriteTimeUtc), SafeTicks(() => di.CreationTimeUtc), 0, ctx.Category, ctx.RuleId, FileKind.Other);
        }
        var pool = new DrivePool();
        pool.Stack.Push(new WorkItem(root, rootIndex, ctx, true));
        pool.Pending = 1;
        var list = new List<Thread>();
        for (var w = 0; w < workers; w++)
        {
            list.Add(new Thread(() =>
            {
                try { WorkerLoop(pool, shared, options.LowPriority, ct); }
                catch (OperationCanceledException) { }
                catch (Exception ex) { onError(ex); }
            }) { IsBackground = true, Name = $"scan-{root}-{w}" });
        }
        return list;
    }

    /// <summary>Scans via the MFT; if the MFT cannot be read, falls back to directory enumeration for this drive.</summary>
    private void ScanRootWithMft(string root, int workers, Shared shared, ScanOptions options, CancellationToken ct)
    {
        if (options.LowPriority) NativeMethods.EnterBackgroundMode();
        MftScanService.Result? snap = null;
        try
        {
            shared.CurrentPath = $"{root} – đang đọc MFT...";
            snap = MftScanService.GetSnapshot(root, options.UseUsnCache, new Progress<string>(m => shared.CurrentPath = m), ct);
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception ex)
        {
            shared.Methods[root] = $"Duyệt thư mục (không đọc được MFT: {ex.Message})";
        }
        finally
        {
            if (options.LowPriority) NativeMethods.LeaveBackgroundMode();
        }

        if (snap == null)
        {
            Exception? err = null;
            var pool = CreateEnumerationPool(root, workers, shared, options, ct, ex => err ??= ex);
            foreach (var t in pool) t.Start();
            foreach (var t in pool) t.Join();
            if (err != null) throw err;
            return;
        }

        shared.CurrentPath = $"{root} – đang dựng cây thư mục từ MFT...";
        var stats = snap.Snapshot.BuildIndex(shared.Index, shared.IndexLock, root, _classifier, ct);
        Interlocked.Add(ref shared.Files, stats.Files);
        Interlocked.Add(ref shared.Dirs, stats.Directories);
        Interlocked.Add(ref shared.Bytes, stats.Bytes);
        Interlocked.Add(ref shared.HardLinks, stats.HardLinks);
        shared.Methods[root] = $"{snap.Method} – {snap.ReadTime.TotalSeconds:0.0}s";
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
