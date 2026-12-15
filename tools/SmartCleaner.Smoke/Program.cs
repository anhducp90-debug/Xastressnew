// Headless smoke test: scans a real drive and runs every analysis + fix detection (no deletion).
// Usage: SmartCleaner.Smoke [root]   (default: system drive)
using System.Diagnostics;
using SmartCleaner.Core;
using SmartCleaner.Core.Analysis;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Fixes;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Platform;
using SmartCleaner.Core.Scanning;
using SmartCleaner.Core.Usage;

var folders = KnownFolders.FromEnvironment();
var root = args.Length > 0 ? args[0] : (folders.SystemDrive.Length > 0 ? folders.SystemDrive + "\\" : "/");
Console.OutputEncoding = System.Text.Encoding.UTF8;
Console.WriteLine($"Admin: {Elevation.IsAdministrator}  Root: {root}  Seek penalty: {NativeMethods.HasSeekPenalty(root)}");
foreach (var (k, v) in folders.Tokens) Console.WriteLine($"  {{{k}}} = {v}");

var classifier = new Classifier(RuleSet.LoadDefault(), folders);
var before = GC.GetTotalMemory(true);
var result = new Scanner(classifier).Scan(new ScanOptions { Roots = new[] { root } }, null, CancellationToken.None);
var idx = result.Index;
var after = GC.GetTotalMemory(true);
Console.WriteLine($"\nSCAN: {result.Files:N0} files, {result.Directories:N0} dirs in {result.Elapsed.TotalSeconds:0.00}s; inaccessible dirs {result.InaccessibleDirectories:N0}");
Console.WriteLine($"Index estimate {Format.Bytes(idx.EstimatedMemoryBytes)}, managed heap delta {Format.Bytes(after - before)}; drive types: {string.Join(",", result.DriveTypes.Values)}");
foreach (var s in result.InaccessibleSamples.Take(5)) Console.WriteLine("  no access: " + s);

var sw = Stopwatch.StartNew();
var ev = UsageResolver.Collect(folders);
var matched = UsageResolver.Apply(idx, ev);
Console.WriteLine($"\nUSAGE: {ev.LastAccessStatus}; evidence {ev.Entries.Count}, matched {matched} ({sw.ElapsedMilliseconds} ms)");

Console.WriteLine("\nCATEGORIES:");
foreach (var (cat, st) in Reports.CategoryStats(idx)) Console.WriteLine($"  {cat,-13} {Format.Bytes(st.Bytes),12} {st.Files,12:N0} files");

// Sanity checks on classification of well-known paths
void Check(string path, Category expected)
{
    var i = idx.FindByPath(path);
    var actual = i >= 0 ? idx.Category(i).ToString() : "(not found)";
    Console.WriteLine($"  [{(actual == expected.ToString() ? "OK " : "BAD")}] {path} => {actual} (expected {expected})");
}
if (OperatingSystem.IsWindows())
{
    Console.WriteLine("\nCLASSIFICATION CHECKS:");
    Check(Path.Combine(folders.WindowsDir, "System32"), Category.Protected);
    Check(Path.Combine(folders.WindowsDir, "Temp"), Category.SystemJunk);
    Check(folders.ProgramFiles, Category.Application);
    Check(folders.Temp, Category.SystemJunk);
    Check(folders.UserProfile, Category.Personal);
    Check(Path.Combine(folders.UserProfile, "AppData"), Category.Application);
    Check(Path.Combine(root, "pagefile.sys"), Category.Protected);
}

Console.WriteLine("\nJUNK GROUPS:");
foreach (var g in Reports.JunkGroups(idx, classifier.JunkRules, DateTime.UtcNow))
    Console.WriteLine($"  {g.Rule.Id,-24} {Format.Bytes(g.Bytes),12} {g.Files.Count,10:N0} files (young skipped {Format.Bytes(g.SkippedYoungBytes)})");

Console.WriteLine("\nSUGGESTIONS:");
foreach (var s in SuggestionEngine.Build(idx, folders, DateTime.UtcNow)) Console.WriteLine($"  {s.Id,-22} {Format.Bytes(s.Bytes),12} {s.Items.Count,8:N0} items");

Console.WriteLine("\nLARGEST FILES:");
foreach (var i in Reports.LargestFiles(idx, 10)) Console.WriteLine($"  {Format.Bytes(idx.Size(i)),10}  {idx.Category(i),-12} {idx.FullPath(i)}");

var personal = Enumerable.Range(0, idx.Count).Where(i => !idx.IsDirectory(i) && idx.Category(i) == Category.Personal).ToList();
sw.Restart();
var dups = DuplicateFinder.Find(idx, personal, 1 << 20, null, CancellationToken.None);
Console.WriteLine($"\nDUPLICATES: {dups.Count} groups, wasted {Format.Bytes(dups.Sum(d => d.WastedBytes))} ({sw.ElapsedMilliseconds} ms)");

if (OperatingSystem.IsWindows())
{
    Console.WriteLine("\nSYSTEM FIXES (detect only):");
    var ctx = new FixContext { Folders = folders, Index = idx };
    foreach (var fix in SystemFixes.Build())
    {
        sw.Restart();
        try
        {
            var st = await fix.Detect(ctx, CancellationToken.None);
            Console.WriteLine($"  {fix.Id,-14} {(st.ReclaimableBytes is long b ? Format.Bytes(b) : "-"),12}  {st.Summary}  ({sw.ElapsedMilliseconds} ms)");
        }
        catch (Exception ex) { Console.WriteLine($"  {fix.Id,-14} ERROR {ex.GetType().Name}: {ex.Message}"); }
    }
    var (used, scanned, unexplained) = SystemFixes.UnexplainedSpace(idx, root);
    Console.WriteLine($"\nDRIVE: used {Format.Bytes(used)}, scanned {Format.Bytes(scanned)}, unexplained {Format.Bytes(unexplained)}");
}
Console.WriteLine("\nSMOKE OK");
