using System.Diagnostics;
using System.Text;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Ntfs;
using Xunit;
using Xunit.Abstractions;

namespace SmartCleaner.Tests;

/// <summary>
/// Tests the MFT reader against a REAL NTFS volume: created with mkntfs, populated via ntfs-3g (FUSE),
/// then read raw. Skipped (returns early) if the machine has no ntfs-3g/FUSE (e.g. the Windows CI).
/// </summary>
public sealed class NtfsImage : IDisposable
{
    public string Dir { get; } = Path.Combine(Path.GetTempPath(), "sc-ntfs-" + Guid.NewGuid().ToString("N"));
    public string Image => Path.Combine(Dir, "vol.img");
    public string Mount => Path.Combine(Dir, "mnt");
    public bool Available { get; }

    public NtfsImage(int sizeMb = 96, string extraMkntfsArgs = "")
    {
        if (!OperatingSystem.IsLinux() || !File.Exists("/dev/fuse") || Which("mkntfs") == null || Which("ntfs-3g") == null) return;
        Directory.CreateDirectory(Mount);
        using (var f = File.Create(Image)) f.SetLength(sizeMb * 1024L * 1024);
        if (Run(Which("mkntfs")!, $"-F -Q -q {extraMkntfsArgs} \"{Image}\"") != 0) return;
        Available = true;
    }

    public bool MountRw() => Run(Which("ntfs-3g")!, $"\"{Image}\" \"{Mount}\"") == 0;
    public void Unmount()
    {
        if (Run("fusermount", $"-u \"{Mount}\"") != 0) Run("umount", $"\"{Mount}\"");
    }

    public static string? Which(string name)
    {
        foreach (var d in new[] { "/usr/sbin", "/usr/bin", "/sbin", "/bin" })
            if (File.Exists(Path.Combine(d, name))) return Path.Combine(d, name);
        return null;
    }

    public static int Run(string exe, string args)
    {
        try
        {
            using var p = Process.Start(new ProcessStartInfo(exe, args) { RedirectStandardError = true, RedirectStandardOutput = true })!;
            p.WaitForExit(60_000);
            return p.ExitCode;
        }
        catch { return -1; }
    }

    public void Dispose()
    {
        try { Unmount(); } catch { }
        try { Directory.Delete(Dir, true); } catch { }
    }
}

public class NtfsMftTests
{
    private readonly ITestOutputHelper _out;
    public NtfsMftTests(ITestOutputHelper output) => _out = output;

    private const string Root = "/ntfsroot";

    private static Classifier PlainClassifier() => new(RuleSet.LoadDefault(), new KnownFolders());

    private static void Write(string path, int size, byte fill = 0x41)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        var data = new byte[size];
        Array.Fill(data, fill);
        File.WriteAllBytes(path, data);
    }

    /// <summary>Populates the volume and returns (relative path -> size) of the expected files, plus the hard-link groups.</summary>
    private static Dictionary<string, long> Populate(string m)
    {
        Write(Path.Combine(m, "small.txt"), 100);                      // resident $DATA
        Write(Path.Combine(m, "docs", "report.pdf"), 50_000);          // non-resident
        Write(Path.Combine(m, "docs", "Tài liệu", "báo cáo.docx"), 12_345);
        Write(Path.Combine(m, "big", "video.mp4"), 3_000_000);
        Write(Path.Combine(m, "a", "b", "c", "deep.bin"), 777);
        Directory.CreateDirectory(Path.Combine(m, "empty"));

        // Many files => the MFT grows; interleave with large writes so the MFT can fragment.
        for (var i = 0; i < 1500; i++)
        {
            Write(Path.Combine(m, "many", $"f{i:0000}.dat"), 10 + i % 700);
            if (i % 300 == 0) Write(Path.Combine(m, "filler", $"blk{i}.bin"), 1_000_000, 0x55);
        }

        // Hard links: 1 file, 2 names
        Write(Path.Combine(m, "hl", "original.bin"), 40_000);
        Directory.CreateDirectory(Path.Combine(m, "hl2"));
        File.CreateSymbolicLink(Path.Combine(m, "hl", "sym-to-original"), Path.Combine(m, "hl", "original.bin"));
        NtfsImage.Run("/bin/ln", $"\"{Path.Combine(m, "hl", "original.bin")}\" \"{Path.Combine(m, "hl2", "second-name.bin")}\"");

        // A file with very many hard links => $FILE_NAME spills into extension records ($ATTRIBUTE_LIST).
        Write(Path.Combine(m, "manylinks", "target.bin"), 20_000);
        for (var i = 0; i < 120; i++)
            NtfsImage.Run("/bin/ln", $"\"{Path.Combine(m, "manylinks", "target.bin")}\" \"{Path.Combine(m, "manylinks", $"link-{i:000}-{new string('x', 60)}.bin")}\"");

        // A file that was deleted (its record is no longer in use).
        Write(Path.Combine(m, "gone.txt"), 5000);
        File.Delete(Path.Combine(m, "gone.txt"));

        var expected = new Dictionary<string, long>();
        foreach (var f in Directory.EnumerateFiles(m, "*", new EnumerationOptions { RecurseSubdirectories = true, AttributesToSkip = 0 }))
        {
            var fi = new FileInfo(f);
            if (fi.LinkTarget != null) continue;
            expected[Path.GetRelativePath(m, f)] = fi.Length;
        }
        return expected;
    }

    [Fact]
    public void Mft_scan_matches_the_file_system()
    {
        using var img = new NtfsImage();
        if (!img.Available || !img.MountRw()) { _out.WriteLine("SKIP: ntfs-3g/FUSE not available"); return; }
        Dictionary<string, long> expected;
        try { expected = Populate(img.Mount); }
        finally { img.Unmount(); }

        using var reader = MftReader.OpenImage(img.Image);
        _out.WriteLine($"cluster {reader.BytesPerCluster}, record {reader.RecordSize}, MFT {reader.MftSize:N0} bytes, {reader.RecordCount:N0} records, runs {reader.MftRuns.Count}");
        var sw = Stopwatch.StartNew();
        var snap = MftSnapshot.FromReader(reader, null, CancellationToken.None);
        var index = new FileIndex();
        var stats = snap.BuildIndex(index, new object(), Root, PlainClassifier(), CancellationToken.None);
        index.Complete();
        _out.WriteLine($"{stats.Files:N0} files, {stats.Directories:N0} dirs, {stats.HardLinks} hard links in {sw.ElapsedMilliseconds} ms");

        // Every real file must be present with the right size (hard links: 1 name carries the size).
        var linkGroups = new[]
        {
            expected.Keys.Where(k => k.StartsWith("hl")).ToList(),
            expected.Keys.Where(k => k.StartsWith("manylinks")).ToList(),
        };
        foreach (var (rel, size) in expected)
        {
            var i = index.FindByPath(Path.Combine(Root, rel));
            Assert.True(i >= 0, "missing in MFT index: " + rel);
            if (linkGroups.Any(g => g.Contains(rel))) continue;
            Assert.Equal(size, index.Size(i));
            Assert.False(index.IsDirectory(i));
        }
        foreach (var g in linkGroups)
        {
            var sizes = g.Select(r => index.Size(index.FindByPath(Path.Combine(Root, r)))).ToList();
            Assert.Equal(expected[g[0]], sizes.Max());
            Assert.Single(sizes, s => s > 0);
            Assert.Equal(g.Count - 1, g.Count(r => (index.Flags(index.FindByPath(Path.Combine(Root, r))) & EntryFlags.HardLink) != 0));
        }
        Assert.Equal(121, linkGroups[1].Count);

        Assert.Equal(-1, index.FindByPath(Path.Combine(Root, "gone.txt")));
        Assert.True(index.IsDirectory(index.FindByPath(Path.Combine(Root, "empty"))));
        var sym = index.FindByPath(Path.Combine(Root, "hl", "sym-to-original"));
        // ntfs-3g writes symlinks either as a reparse point or as an Interix file (System attribute): never as a normal file.
        Assert.True((index.Flags(sym) & (EntryFlags.ReparsePoint | EntryFlags.SystemAttribute)) != 0);

        // NTFS metadata files ($MFT, $LogFile…) are visible and protected => no "unexplained" space.
        var mft = index.FindByPath(Path.Combine(Root, "$MFT"));
        Assert.True(mft >= 0);
        Assert.Equal(Category.Protected, index.Category(mft));
        Assert.Equal(reader.MftSize, index.Size(mft));

        // The total size of user files equals the expected total (hard links counted once).
        var userTotal = expected.Where(kv => !kv.Key.StartsWith("hl") && !kv.Key.StartsWith("manylinks")).Sum(kv => kv.Value) + 40_000 + 20_000
            + ((index.Flags(sym) & EntryFlags.ReparsePoint) == 0 ? index.Size(sym) : 0); // Interix symlink = small real file
        var rootUser = index.Children(index.Roots[0]).Where(c => !index.NameSpan(c).StartsWith("$")).Sum(index.Size);
        Assert.Equal(userTotal, rootUser);
    }

    [Fact]
    public void Snapshot_roundtrip_and_incremental_record_updates_match_a_full_rescan()
    {
        using var img = new NtfsImage();
        if (!img.Available || !img.MountRw()) { _out.WriteLine("SKIP: ntfs-3g/FUSE not available"); return; }
        try { Populate(img.Mount); }
        finally { img.Unmount(); }

        var cache = Path.Combine(img.Dir, "snap.bin");
        using (var reader = MftReader.OpenImage(img.Image))
        {
            var snap1 = MftSnapshot.FromReader(reader, null, CancellationToken.None);
            snap1.NextUsn = 12345;
            snap1.Save(cache);
        }

        // Change the volume: add, delete, move, enlarge files.
        Assert.True(img.MountRw());
        try
        {
            var m = img.Mount;
            Write(Path.Combine(m, "new", "added.bin"), 123_456);
            File.Delete(Path.Combine(m, "docs", "report.pdf"));
            Directory.Move(Path.Combine(m, "a", "b"), Path.Combine(m, "moved-b"));
            Write(Path.Combine(m, "small.txt"), 900_000);
            for (var i = 0; i < 200; i++) File.Delete(Path.Combine(m, "many", $"f{i:0000}.dat"));
        }
        finally { img.Unmount(); }

        using var r2 = MftReader.OpenImage(img.Image);
        var loaded = MftSnapshot.TryLoad(cache);
        Assert.NotNull(loaded);
        Assert.Equal(12345, loaded!.NextUsn);
        // Without a journal (ntfs-3g does not write USN), simulate "every record changed" to exercise the random-access read path.
        loaded.EnsureCapacity(r2.RecordCount);
        for (long rec = 0; rec < r2.RecordCount; rec++) MftScanService.ApplyRecord(r2, loaded, rec);
        loaded.RecountInUse();

        var fresh = MftSnapshot.FromReader(r2, null, CancellationToken.None);
        string Dump(MftSnapshot s)
        {
            var idx = new FileIndex();
            s.BuildIndex(idx, new object(), Root, PlainClassifier(), CancellationToken.None);
            idx.Complete();
            var sb = new StringBuilder();
            foreach (var p in Enumerable.Range(0, idx.Count).Select(i => $"{idx.FullPath(i)}|{idx.Size(i)}|{idx.Flags(i)}").OrderBy(x => x, StringComparer.Ordinal))
                sb.AppendLine(p);
            return sb.ToString();
        }
        var a = Dump(loaded);
        var b = Dump(fresh);
        Assert.Equal(b, a);
        Assert.Contains($"{Root}/new/added.bin|123456", a);
        Assert.Contains($"{Root}/moved-b/c/deep.bin|777", a);
        Assert.Contains($"{Root}/small.txt|900000", a);
        Assert.DoesNotContain("report.pdf", a);
    }

    [Fact]
    public void Works_with_4k_sectors_and_64k_clusters()
    {
        using var img = new NtfsImage(256, "-s 4096 -c 65536");
        if (!img.Available || !img.MountRw()) { _out.WriteLine("SKIP: ntfs-3g/FUSE not available"); return; }
        try
        {
            for (var i = 0; i < 300; i++) Write(Path.Combine(img.Mount, "d", $"f{i}.bin"), 1000 + i);
        }
        finally { img.Unmount(); }
        using var reader = MftReader.OpenImage(img.Image);
        Assert.Equal(4096, reader.BytesPerSector);
        Assert.Equal(65536, reader.BytesPerCluster);
        var snap = MftSnapshot.FromReader(reader, null, CancellationToken.None);
        var index = new FileIndex();
        snap.BuildIndex(index, new object(), Root, PlainClassifier(), CancellationToken.None);
        index.Complete();
        var d = index.FindByPath(Path.Combine(Root, "d"));
        Assert.Equal(Enumerable.Range(0, 300).Sum(i => 1000L + i), index.Size(d));
        Assert.Equal(300, index.Children(d).Count());
        // Random-access read of a record also works with 4 KB sectors.
        Assert.NotNull(reader.ReadRecordFull(reader.RecordCount - 1));
    }

    [Fact]
    public void Data_runs_are_decoded_with_signed_offsets_and_sparse_runs()
    {
        // run 1: len 0x18 clusters at LCN 0x5634; run 2: len 0x10 at offset -0x100; run 3: sparse len 8
        var bytes = new byte[] { 0x21, 0x18, 0x34, 0x56, 0x21, 0x10, 0x00, 0xFF, 0x01, 0x08, 0x00 };
        var runs = MftReader.DecodeRuns(bytes);
        Assert.Equal(new[] { (0x5634L, 0x18L), (0x5534L, 0x10L), (-1L, 8L) }, runs);
    }

    [Fact]
    public void Usn_v2_records_are_parsed()
    {
        var name = Encoding.Unicode.GetBytes("file.txt");
        var recLen = (60 + name.Length + 7) & ~7;
        var buf = new byte[8 + recLen * 2];
        BitConverter.GetBytes(999L).CopyTo(buf, 0);
        for (var k = 0; k < 2; k++)
        {
            var o = 8 + k * recLen;
            BitConverter.GetBytes(recLen).CopyTo(buf, o);
            BitConverter.GetBytes((ushort)2).CopyTo(buf, o + 4);
            BitConverter.GetBytes((0x0003L << 48) | (100L + k)).CopyTo(buf, o + 8); // sequence number in the high bits
            BitConverter.GetBytes(5L).CopyTo(buf, o + 16);
            BitConverter.GetBytes(UsnJournal.USN_REASON_FILE_DELETE).CopyTo(buf, o + 40);
            BitConverter.GetBytes((ushort)name.Length).CopyTo(buf, o + 56);
            BitConverter.GetBytes((ushort)60).CopyTo(buf, o + 58);
            name.CopyTo(buf, o + 60);
        }
        var list = new List<UsnChange>();
        Assert.Equal(999, UsnJournal.ParseRecords(buf, list));
        Assert.Equal(2, list.Count);
        Assert.Equal(100, list[0].RecordNumber);
        Assert.Equal(101, list[1].RecordNumber);
        Assert.Equal(5, list[0].ParentRecordNumber);
        Assert.Equal("file.txt", list[1].Name);
    }
}
