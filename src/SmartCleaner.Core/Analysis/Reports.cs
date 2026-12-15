using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Analysis;

public sealed class CategoryStat
{
    public Category Category { get; init; }
    public long Bytes { get; set; }
    public long Files { get; set; }
}

public sealed class JunkGroup
{
    public required JunkRule Rule { get; init; }
    public short RuleId { get; init; }
    public List<int> Files { get; } = new();
    public long Bytes { get; set; }
    /// <summary>Files under the rule but still too new (younger than MinAgeHours) — skipped.</summary>
    public long SkippedYoungBytes { get; set; }
}

public static class Reports
{
    public static Dictionary<Category, CategoryStat> CategoryStats(FileIndex index)
    {
        var d = Enum.GetValues<Category>().ToDictionary(c => c, c => new CategoryStat { Category = c });
        for (var i = 0; i < index.Count; i++)
        {
            if (index.IsDirectory(i) || (index.Flags(i) & EntryFlags.CloudPlaceholder) != 0) continue;
            var s = d[index.Category(i)];
            s.Bytes += index.Size(i);
            s.Files++;
        }
        return d;
    }

    public static List<JunkGroup> JunkGroups(FileIndex index, IReadOnlyList<JunkRule> rules, DateTime nowUtc)
    {
        var groups = new JunkGroup?[rules.Count];
        var now = nowUtc.Ticks;
        for (var i = 0; i < index.Count; i++)
        {
            if (index.IsDirectory(i) || index.Category(i) != Category.SystemJunk) continue;
            var r = index.RuleId(i);
            if (r < 0 || r >= rules.Count) continue;
            var g = groups[r] ??= new JunkGroup { Rule = rules[r], RuleId = r };
            var newest = Math.Max(index.LastWriteTicks(i), index.CreatedTicks(i));
            var ageHours = (now - newest) / (double)TimeSpan.TicksPerHour;
            if (ageHours < rules[r].MinAgeHours)
            {
                g.SkippedYoungBytes += index.Size(i);
                continue;
            }
            g.Files.Add(i);
            g.Bytes += index.Size(i);
        }
        return groups.Where(g => g != null && (g.Files.Count > 0 || g.SkippedYoungBytes > 0)).Select(g => g!)
            .OrderByDescending(g => g.Bytes).ToList();
    }

    /// <summary>Total of a drive's scanned files (excluding cloud placeholders).</summary>
    public static long ScannedBytesForRoot(FileIndex index, string root)
    {
        foreach (var r in index.Roots)
            if (string.Equals(index.Name(r).TrimEnd('\\', '/'), root.TrimEnd('\\', '/'), StringComparison.OrdinalIgnoreCase))
                return index.Size(r);
        return 0;
    }

    /// <summary>Largest descendants (files or directories) under a given node, for the "space hogs" view.</summary>
    public static List<int> LargestChildren(FileIndex index, int dir, int take = 200)
    {
        var list = new List<int>();
        for (var c = index.FirstChild(dir); c >= 0; c = index.NextSibling(c)) list.Add(c);
        list.Sort((a, b) => index.Size(b).CompareTo(index.Size(a)));
        return list.Count > take ? list.GetRange(0, take) : list;
    }

    /// <summary>Largest files across the whole drive.</summary>
    public static List<int> LargestFiles(FileIndex index, int take, Func<int, bool>? filter = null)
    {
        var heap = new PriorityQueue<int, long>();
        for (var i = 0; i < index.Count; i++)
        {
            if (index.IsDirectory(i) || (index.Flags(i) & EntryFlags.CloudPlaceholder) != 0) continue;
            if (filter != null && !filter(i)) continue;
            heap.Enqueue(i, index.Size(i));
            if (heap.Count > take) heap.Dequeue();
        }
        var result = new List<int>(heap.Count);
        while (heap.Count > 0) result.Add(heap.Dequeue());
        result.Reverse();
        return result;
    }
}
