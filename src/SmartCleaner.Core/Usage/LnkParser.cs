using System.Buffers.Binary;
using System.Text;

namespace SmartCleaner.Core.Usage;

/// <summary>
/// Minimal Shell Link (.lnk, MS-SHLLINK) parser that reads the target path. Fully managed
/// (no COM), so it is fast when parsing hundreds of shortcuts in the Recent folder.
/// </summary>
public static class LnkParser
{
    private const uint HasLinkTargetIdList = 0x1, HasLinkInfo = 0x2, HasName = 0x4, HasRelativePath = 0x8, IsUnicode = 0x80;

    public static string? GetTarget(string lnkPath)
    {
        try
        {
            var data = File.ReadAllBytes(lnkPath);
            return GetTarget(data, Path.GetDirectoryName(lnkPath));
        }
        catch
        {
            return null;
        }
    }

    public static string? GetTarget(ReadOnlySpan<byte> d, string? lnkDirectory)
    {
        if (d.Length < 0x4C || BinaryPrimitives.ReadUInt32LittleEndian(d) != 0x4C) return null;
        var flags = BinaryPrimitives.ReadUInt32LittleEndian(d[0x14..]);
        var pos = 0x4C;

        if ((flags & HasLinkTargetIdList) != 0)
        {
            if (pos + 2 > d.Length) return null;
            pos += 2 + BinaryPrimitives.ReadUInt16LittleEndian(d[pos..]);
        }

        string? localPath = null;
        if ((flags & HasLinkInfo) != 0)
        {
            if (pos + 0x1C > d.Length) return null;
            var li = d[pos..];
            var liSize = (int)BinaryPrimitives.ReadUInt32LittleEndian(li);
            var liHeader = (int)BinaryPrimitives.ReadUInt32LittleEndian(li[4..]);
            var liFlags = BinaryPrimitives.ReadUInt32LittleEndian(li[8..]);
            if (liSize <= 0 || pos + liSize > d.Length) return null;
            li = li[..liSize];

            string? basePath = null, suffix = null;
            if ((liFlags & 0x1) != 0)
            {
                if (liHeader >= 0x24)
                {
                    var uoff = (int)BinaryPrimitives.ReadUInt32LittleEndian(li[0x1C..]);
                    if (uoff > 0 && uoff < li.Length) basePath = ReadUnicodeZ(li[uoff..]);
                }
                if (basePath == null)
                {
                    var off = (int)BinaryPrimitives.ReadUInt32LittleEndian(li[0x10..]);
                    if (off > 0 && off < li.Length) basePath = ReadAnsiZ(li[off..]);
                }
            }
            else if ((liFlags & 0x2) != 0)
            {
                var cnrlOff = (int)BinaryPrimitives.ReadUInt32LittleEndian(li[0x14..]);
                if (cnrlOff > 0 && cnrlOff + 0x14 <= li.Length)
                {
                    var cnrl = li[cnrlOff..];
                    var netOff = (int)BinaryPrimitives.ReadUInt32LittleEndian(cnrl[8..]);
                    if (netOff > 0 && netOff < cnrl.Length) basePath = ReadAnsiZ(cnrl[netOff..]);
                }
            }

            if (liHeader >= 0x24)
            {
                var usoff = (int)BinaryPrimitives.ReadUInt32LittleEndian(li[0x20..]);
                if (usoff > 0 && usoff < li.Length) suffix = ReadUnicodeZ(li[usoff..]);
            }
            if (suffix == null)
            {
                var soff = (int)BinaryPrimitives.ReadUInt32LittleEndian(li[0x18..]);
                if (soff > 0 && soff < li.Length) suffix = ReadAnsiZ(li[soff..]);
            }

            if (basePath != null)
            {
                localPath = string.IsNullOrEmpty(suffix) ? basePath
                    : basePath.EndsWith('\\') ? basePath + suffix : basePath + "\\" + suffix;
            }
            pos += liSize;
        }

        // StringData: NAME, RELATIVE_PATH... (used as a fallback when the ANSI path has lost its Unicode characters).
        string? relative = null;
        var unicode = (flags & IsUnicode) != 0;
        if ((flags & HasName) != 0) pos = SkipString(d, pos, unicode, out _);
        if ((flags & HasRelativePath) != 0 && pos >= 0) pos = SkipString(d, pos, unicode, out relative);

        if (localPath != null && !localPath.Contains('?')) return localPath;
        if (relative != null && lnkDirectory != null)
        {
            try { return Path.GetFullPath(Path.Combine(lnkDirectory, relative.Replace('\\', Path.DirectorySeparatorChar))); }
            catch { }
        }
        return localPath;
    }

    private static int SkipString(ReadOnlySpan<byte> d, int pos, bool unicode, out string? value)
    {
        value = null;
        if (pos < 0 || pos + 2 > d.Length) return -1;
        var count = BinaryPrimitives.ReadUInt16LittleEndian(d[pos..]);
        pos += 2;
        var bytes = unicode ? count * 2 : count;
        if (pos + bytes > d.Length) return -1;
        value = unicode ? Encoding.Unicode.GetString(d.Slice(pos, bytes)) : AnsiEncoding.GetString(d.Slice(pos, bytes));
        return pos + bytes;
    }

    private static string ReadUnicodeZ(ReadOnlySpan<byte> s)
    {
        var len = 0;
        while (len + 1 < s.Length && (s[len] != 0 || s[len + 1] != 0)) len += 2;
        return Encoding.Unicode.GetString(s[..len]);
    }

    private static string ReadAnsiZ(ReadOnlySpan<byte> s)
    {
        var z = s.IndexOf((byte)0);
        return AnsiEncoding.GetString(z < 0 ? s : s[..z]);
    }

    private static Encoding? _ansi;

    private static Encoding AnsiEncoding
    {
        get
        {
            if (_ansi != null) return _ansi;
            try
            {
                Encoding.RegisterProvider(CodePagesEncodingProvider.Instance);
                _ansi = Encoding.GetEncoding(System.Globalization.CultureInfo.CurrentCulture.TextInfo.ANSICodePage);
            }
            catch
            {
                _ansi = Encoding.Latin1;
            }
            return _ansi;
        }
    }
}
