namespace SmartCleaner.Core.Indexing;

/// <summary>The 3 main classification tiers (plus supporting groups).</summary>
public enum Category : byte
{
    Unknown = 0,
    /// <summary>Do not delete: Windows, boot files, pagefile, files protected by the system.</summary>
    Protected = 1,
    /// <summary>Applications and their data (Program Files, AppData...). Do not delete by hand.</summary>
    Application = 2,
    /// <summary>System junk that can be deleted safely according to the rules.</summary>
    SystemJunk = 3,
    /// <summary>Personal user data.</summary>
    Personal = 4,
    /// <summary>Excluded by the user: never touched.</summary>
    UserExcluded = 5,
}

public enum FileKind : byte
{
    Other = 0,
    Document,
    Image,
    Video,
    Audio,
    Archive,
    Installer,
    DiskImage,
    Code,
    Executable,
    System,
}

public enum RiskLevel : byte
{
    Low = 0,
    Medium = 1,
    High = 2,
}

[Flags]
public enum EntryFlags : byte
{
    None = 0,
    Directory = 1,
    ReparsePoint = 2,
    /// <summary>OneDrive/cloud placeholder: data not on disk.</summary>
    CloudPlaceholder = 4,
    Hidden = 8,
    SystemAttribute = 16,
    Inaccessible = 32,
    ReadOnly = 64,
    /// <summary>Secondary name of a file that has several hard links (size counted on the first name only).</summary>
    HardLink = 128,
}

/// <summary>Source of the "last opened" timestamp, so the user can see how reliable it is.</summary>
public enum LastUsedSource : byte
{
    Modified = 0,
    Created = 1,
    Accessed = 2,
    RecentItems = 3,
    OfficeMru = 4,
}

public static class EnumText
{
    public static string ToVietnamese(this Category c) => c switch
    {
        Category.Protected => "Hệ thống – không được xoá",
        Category.Application => "Ứng dụng & dữ liệu ứng dụng",
        Category.SystemJunk => "Rác hệ thống",
        Category.Personal => "Dữ liệu cá nhân",
        Category.UserExcluded => "Bị loại trừ (người dùng)",
        _ => "Chưa phân loại",
    };

    public static string ToVietnamese(this FileKind k) => k switch
    {
        FileKind.Document => "Tài liệu",
        FileKind.Image => "Hình ảnh",
        FileKind.Video => "Video",
        FileKind.Audio => "Âm thanh",
        FileKind.Archive => "Tệp nén",
        FileKind.Installer => "Bộ cài đặt",
        FileKind.DiskImage => "Ảnh đĩa (ISO/VHD)",
        FileKind.Code => "Mã nguồn",
        FileKind.Executable => "Chương trình",
        FileKind.System => "Tệp hệ thống",
        _ => "Khác",
    };

    public static string ToVietnamese(this RiskLevel r) => r switch
    {
        RiskLevel.Low => "Thấp",
        RiskLevel.Medium => "Trung bình",
        _ => "Cao",
    };

    public static string ToVietnamese(this LastUsedSource s) => s switch
    {
        LastUsedSource.RecentItems => "Recent Items (tin cậy cao)",
        LastUsedSource.OfficeMru => "Office MRU (tin cậy cao)",
        LastUsedSource.Accessed => "Last Access (trung bình)",
        LastUsedSource.Created => "Ngày tạo/sao chép (thấp)",
        _ => "Ngày sửa (thấp)",
    };
}
