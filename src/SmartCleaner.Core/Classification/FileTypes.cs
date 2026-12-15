using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Classification;

public static class FileTypes
{
    private static readonly Dictionary<string, FileKind> Map = Build();

    private static Dictionary<string, FileKind> Build()
    {
        var d = new Dictionary<string, FileKind>(StringComparer.OrdinalIgnoreCase);
        void Add(FileKind k, params string[] exts) { foreach (var e in exts) d[e] = k; }

        Add(FileKind.Document, "doc", "docx", "docm", "dot", "dotx", "xls", "xlsx", "xlsm", "xlsb", "csv", "ppt", "pptx", "pptm",
            "pdf", "txt", "rtf", "odt", "ods", "odp", "md", "epub", "mobi", "xps", "one", "pub", "vsd", "vsdx", "pages", "numbers", "key", "tex");
        Add(FileKind.Image, "jpg", "jpeg", "png", "gif", "bmp", "tif", "tiff", "webp", "heic", "heif", "svg", "ico", "psd", "ai",
            "raw", "cr2", "cr3", "nef", "arw", "dng", "orf", "rw2", "xcf", "avif", "jfif");
        Add(FileKind.Video, "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "mpg", "mpeg", "3gp", "ts", "mts", "m2ts", "vob", "prproj", "veg");
        Add(FileKind.Audio, "mp3", "wav", "flac", "aac", "ogg", "m4a", "wma", "opus", "aiff", "mid", "midi", "amr");
        Add(FileKind.Archive, "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "cab", "lz", "lzma", "tbz2");
        Add(FileKind.Installer, "msi", "msix", "msixbundle", "appx", "appxbundle", "msp", "apk", "xapk");
        Add(FileKind.DiskImage, "iso", "img", "vhd", "vhdx", "vmdk", "vdi", "qcow2", "dmg", "wim", "esd", "bin", "nrg", "ova");
        Add(FileKind.Code, "cs", "java", "py", "js", "ts", "tsx", "jsx", "cpp", "c", "h", "hpp", "go", "rs", "rb", "php", "swift", "kt",
            "sql", "html", "css", "scss", "json", "xml", "yaml", "yml", "sh", "ps1", "bat", "cmd", "ipynb", "sln", "csproj", "vue", "dart");
        Add(FileKind.Executable, "exe", "dll", "com", "scr", "jar", "so", "ocx", "lnk", "url");
        Add(FileKind.System, "sys", "drv", "inf", "cat", "mui", "etl", "evtx", "ini", "dat", "db", "tmp", "log", "pdb", "manifest", "pf");
        return d;
    }

    public static FileKind Detect(ReadOnlySpan<char> fileName, bool inDownloads)
    {
        var dot = fileName.LastIndexOf('.');
        if (dot < 0 || dot == fileName.Length - 1) return FileKind.Other;
        var ext = fileName[(dot + 1)..];
        if (ext.Length > 12) return FileKind.Other;
        if (!Map.TryGetValue(ext.ToString(), out var kind)) return FileKind.Other;
        if (kind == FileKind.Executable && ext.Equals("exe", StringComparison.OrdinalIgnoreCase))
        {
            // An .exe in Downloads, or named setup/install, is almost always an installer.
            if (inDownloads || LooksLikeInstaller(fileName)) return FileKind.Installer;
        }
        return kind;
    }

    private static bool LooksLikeInstaller(ReadOnlySpan<char> name) =>
        name.Contains("setup", StringComparison.OrdinalIgnoreCase) ||
        name.Contains("install", StringComparison.OrdinalIgnoreCase) ||
        name.Contains("_x64", StringComparison.OrdinalIgnoreCase) && name.Contains("win", StringComparison.OrdinalIgnoreCase);
}
