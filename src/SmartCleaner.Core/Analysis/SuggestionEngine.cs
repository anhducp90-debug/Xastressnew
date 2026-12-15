using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Analysis;

public sealed class Suggestion
{
    public required string Id { get; init; }
    public required string Title { get; init; }
    public required string Description { get; init; }
    public RiskLevel Risk { get; init; }
    public List<int> Items { get; } = new();
    public long Bytes { get; set; }
    /// <summary>Allow deleting items that belong to the Application category (node_modules, AVD...).</summary>
    public bool AllowApplicationItems { get; init; }
}

/// <summary>Smart suggestions: groups of data that are very likely no longer needed.</summary>
public static class SuggestionEngine
{
    public static List<Suggestion> Build(FileIndex index, KnownFolders folders, DateTime nowUtc)
    {
        var now = nowUtc.Ticks;
        double AgeDays(int i) => (now - index.LastUsedTicks(i)) / (double)TimeSpan.TicksPerDay;
        bool Usable(int i) => !index.IsDirectory(i) && (index.Flags(i) & (EntryFlags.CloudPlaceholder | EntryFlags.ReparsePoint)) == 0;
        const long MB = 1024 * 1024, GB = 1024 * MB;

        var installers = new Suggestion { Id = "old-installers", Title = "Bộ cài đặt cũ (> 90 ngày không dùng)", Description = "Tệp .exe/.msi đã tải về để cài phần mềm. Thường có thể tải lại từ trang chủ.", Risk = RiskLevel.Low };
        var isos = new Suggestion { Id = "disk-images", Title = "Ảnh đĩa ISO/IMG/VHD lâu không dùng (> 6 tháng)", Description = "Tệp ảnh đĩa có dung lượng lớn, thường chỉ dùng một lần khi cài đặt.", Risk = RiskLevel.Low };
        var videos = new Suggestion { Id = "old-videos", Title = "Video > 50 MB không mở hơn 1 năm", Description = "Cân nhắc chuyển sang ổ ngoài/cloud trước khi xoá.", Risk = RiskLevel.Medium };
        var large = new Suggestion { Id = "large-old", Title = "Tệp rất lớn (> 1 GB) không dùng hơn 6 tháng", Description = "Những tệp chiếm nhiều dung lượng nhất mà bạn đã lâu không mở.", Risk = RiskLevel.Medium };
        var extracted = new Suggestion { Id = "extracted-archives", Title = "Tệp nén đã được giải nén", Description = "Tệp .zip/.rar/.7z có thư mục cùng tên bên cạnh – có thể bạn đã giải nén rồi.", Risk = RiskLevel.Low };
        var downloadsOld = new Suggestion { Id = "downloads-old", Title = "Tệp trong Downloads không dùng hơn 1 năm", Description = "Thư mục Downloads thường tích tụ rất nhiều tệp tạm thời.", Risk = RiskLevel.Medium };
        var nodeModules = new Suggestion { Id = "stale-node-modules", Title = "node_modules của dự án bỏ dở (> 90 ngày)", Description = "Có thể khôi phục bằng 'npm install'.", Risk = RiskLevel.Low, AllowApplicationItems = true };
        var avd = new Suggestion { Id = "android-avd", Title = "Máy ảo Android Emulator (AVD)", Description = "Mỗi AVD có thể 5–20 GB. Xoá những máy ảo không còn dùng.", Risk = RiskLevel.Medium, AllowApplicationItems = true };
        var iphone = new Suggestion { Id = "iphone-backups", Title = "Bản sao lưu iPhone/iPad (iTunes)", Description = "Mỗi bản sao lưu có thể hàng chục GB. Chỉ xoá bản cũ, hoặc chuyển sang ổ khác.", Risk = RiskLevel.High, AllowApplicationItems = true };

        for (var i = 0; i < index.Count; i++)
        {
            if (!Usable(i) || index.Category(i) != Category.Personal) continue;
            var kind = index.Kind(i);
            var size = index.Size(i);
            var age = AgeDays(i);
            if (kind == FileKind.Installer && age > 90) Add(installers, i, size);
            if (kind == FileKind.DiskImage && age > 180 && size > 100 * MB) Add(isos, i, size);
            if (kind == FileKind.Video && age > 365 && size > 50 * MB) Add(videos, i, size);
            if (size > GB && age > 180) Add(large, i, size);
            if (kind == FileKind.Archive && HasExtractedSibling(index, i)) Add(extracted, i, size);
        }

        var dl = index.FindByPath(folders.Downloads);
        if (dl >= 0)
        {
            foreach (var i in index.Descendants(dl))
                if (Usable(i) && index.Category(i) == Category.Personal && AgeDays(i) > 365) Add(downloadsOld, i, index.Size(i));
        }

        for (var i = 0; i < index.Count; i++)
        {
            if (!index.IsDirectory(i) || (index.Flags(i) & EntryFlags.ReparsePoint) != 0) continue;
            var name = index.NameSpan(i);
            if (name.Equals("node_modules", StringComparison.OrdinalIgnoreCase) && !HasAncestorNamed(index, index.Parent(i), "node_modules"))
            {
                var age = (now - index.LastWriteTicks(i)) / (double)TimeSpan.TicksPerDay;
                if (age > 90 && index.Size(i) > 10 * MB && IsUnderPersonalOrProfile(index, i)) Add(nodeModules, i, index.Size(i));
            }
            else if (name.EndsWith(".avd", StringComparison.OrdinalIgnoreCase) && index.Parent(i) >= 0 &&
                     index.NameSpan(index.Parent(i)).Equals("avd", StringComparison.OrdinalIgnoreCase) && index.Size(i) > 100 * MB)
            {
                Add(avd, i, index.Size(i));
            }
        }

        foreach (var backupRoot in new[]
                 {
                     Path.Combine(folders.RoamingAppData, "Apple Computer", "MobileSync", "Backup"),
                     Path.Combine(folders.UserProfile, "Apple", "MobileSync", "Backup"),
                 })
        {
            if (string.IsNullOrEmpty(folders.RoamingAppData)) break;
            var b = index.FindByPath(backupRoot);
            if (b < 0) continue;
            foreach (var c in index.Children(b))
                if (index.IsDirectory(c) && index.Size(c) > 100 * MB) Add(iphone, c, index.Size(c));
        }

        return new[] { installers, large, isos, videos, downloadsOld, extracted, nodeModules, avd, iphone }
            .Where(s => s.Items.Count > 0)
            .OrderByDescending(s => s.Bytes)
            .ToList();
    }

    private static void Add(Suggestion s, int i, long size)
    {
        s.Items.Add(i);
        s.Bytes += size;
    }

    private static bool HasExtractedSibling(FileIndex index, int file)
    {
        var name = index.NameSpan(file);
        var dot = name.LastIndexOf('.');
        if (dot <= 0) return false;
        var stem = name[..dot];
        if (stem.EndsWith(".tar", StringComparison.OrdinalIgnoreCase)) stem = stem[..^4];
        var p = index.Parent(file);
        if (p < 0) return false;
        for (var c = index.FirstChild(p); c >= 0; c = index.NextSibling(c))
            if (index.IsDirectory(c) && index.NameSpan(c).Equals(stem, StringComparison.OrdinalIgnoreCase)) return true;
        return false;
    }

    private static bool HasAncestorNamed(FileIndex index, int start, string name)
    {
        for (var c = start; c >= 0; c = index.Parent(c))
            if (index.NameSpan(c).Equals(name, StringComparison.OrdinalIgnoreCase)) return true;
        return false;
    }

    private static bool IsUnderPersonalOrProfile(FileIndex index, int dir)
    {
        var p = index.Parent(dir);
        return p >= 0 && index.Category(p) == Category.Personal;
    }
}
