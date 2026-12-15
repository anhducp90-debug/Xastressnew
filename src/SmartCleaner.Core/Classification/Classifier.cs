using System.IO.Enumeration;
using System.Text;
using System.Text.RegularExpressions;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.Core.Classification;

/// <summary>Classification context of a directory, inherited down to its children.</summary>
public readonly record struct DirContext(Category Category, short RuleId, bool InDownloads, bool HasFileRules);

/// <summary>
/// Classifies by priority: User exclusion > Junk rule > Root rule (Protected/Application/Personal)
/// > special directory names > inherited from parent.
/// Classification happens per directory while scanning, so each node costs only a dictionary lookup.
/// </summary>
public sealed class Classifier
{
    private readonly char _sep;
    private readonly Dictionary<string, short> _junkDirExact;
    private readonly List<(Regex Regex, string Prefix, short RuleId)> _junkDirWildcards = new();
    private readonly Dictionary<string, short> _junkFileExact;
    private readonly HashSet<string> _dirsWithFileRules;
    private readonly Dictionary<string, Category> _rootExact;
    private readonly List<(Regex Regex, string Prefix, Category Category)> _rootWildcards = new();
    private readonly HashSet<string> _protectedRootFiles;
    private readonly HashSet<string> _skipAtRoot;
    private readonly HashSet<string> _appDirNames;
    private readonly HashSet<string> _exclusions;
    private readonly string _downloads;
    private readonly string _systemDrive;

    public RuleSet Rules { get; }
    public KnownFolders Folders { get; }
    public IReadOnlyList<JunkRule> JunkRules => Rules.Junk;

    public Classifier(RuleSet rules, KnownFolders folders, IEnumerable<string>? exclusions = null, char? separator = null)
    {
        Rules = rules;
        Folders = folders;
        _sep = separator ?? Path.DirectorySeparatorChar;
        var cmp = StringComparer.OrdinalIgnoreCase;
        _junkDirExact = new Dictionary<string, short>(cmp);
        _junkFileExact = new Dictionary<string, short>(cmp);
        _dirsWithFileRules = new HashSet<string>(cmp);
        _rootExact = new Dictionary<string, Category>(cmp);
        _protectedRootFiles = new HashSet<string>(rules.ProtectedFileNamesAtDriveRoot, cmp);
        _skipAtRoot = new HashSet<string>(rules.SkipDirNamesAtDriveRoot, cmp);
        _appDirNames = new HashSet<string>(rules.ApplicationDirNames, cmp);
        _exclusions = new HashSet<string>(cmp);
        foreach (var e in exclusions ?? Array.Empty<string>())
        {
            var n = Normalize(e);
            if (n.Length > 0) _exclusions.Add(n);
        }
        _downloads = Normalize(folders.Downloads);
        _systemDrive = Normalize(folders.SystemDrive);

        var tokens = folders.Tokens;
        for (short r = 0; r < rules.Junk.Count; r++)
        {
            var rule = rules.Junk[r];
            foreach (var p in rule.Paths)
            {
                foreach (var expanded in Expand(p, tokens))
                {
                    if (expanded.Contains('*')) _junkDirWildcards.Add((Compile(expanded), StaticPrefix(expanded), r));
                    else _junkDirExact.TryAdd(expanded, r);
                }
            }
            foreach (var f in rule.Files)
            {
                foreach (var expanded in Expand(f, tokens))
                {
                    _junkFileExact.TryAdd(expanded, r);
                    var dir = ParentOf(expanded);
                    if (dir.Length > 0) _dirsWithFileRules.Add(dir);
                }
            }
        }

        foreach (var root in rules.Roots)
        {
            foreach (var expanded in Expand(root.Path, tokens))
            {
                if (expanded.Contains('*')) _rootWildcards.Add((Compile(expanded), StaticPrefix(expanded), root.Category));
                else _rootExact[expanded] = root.Category;
            }
        }
    }

    private string Normalize(string? path)
    {
        if (string.IsNullOrWhiteSpace(path)) return "";
        var p = path.Replace('\\', _sep).Replace('/', _sep);
        return p.TrimEnd(_sep);
    }

    private string ParentOf(string path)
    {
        var k = path.LastIndexOf(_sep);
        return k > 0 ? path[..k] : "";
    }

    private IEnumerable<string> Expand(string pattern, IReadOnlyDictionary<string, string> tokens)
    {
        var result = pattern;
        foreach (Match m in Regex.Matches(pattern, @"\{([A-Z0-9]+)\}"))
        {
            if (!tokens.TryGetValue(m.Groups[1].Value, out var value) || string.IsNullOrEmpty(value)) yield break;
            result = result.Replace(m.Value, value);
        }
        yield return Normalize(result);
    }

    private static string StaticPrefix(string pattern)
    {
        var k = pattern.IndexOf('*');
        return k < 0 ? pattern : pattern[..k];
    }

    private Regex Compile(string pattern)
    {
        var sb = new StringBuilder("^");
        foreach (var ch in pattern)
        {
            if (ch == '*') sb.Append(@"[^\\/]*");
            else if (ch == _sep) sb.Append(@"[\\/]");
            else sb.Append(Regex.Escape(ch.ToString()));
        }
        sb.Append('$');
        return new Regex(sb.ToString(), RegexOptions.IgnoreCase | RegexOptions.CultureInvariant | RegexOptions.Compiled);
    }

    public bool IsSystemDriveRoot(string rootPath) =>
        _systemDrive.Length > 0 && Normalize(rootPath).Equals(_systemDrive, StringComparison.OrdinalIgnoreCase);

    public DirContext ClassifyRoot(string rootPath)
    {
        var n = Normalize(rootPath);
        if (_exclusions.Contains(n)) return new DirContext(Category.UserExcluded, -1, false, false);
        // System drive root: unknown folders are treated as applications; other drives: personal data.
        var cat = IsSystemDriveRoot(rootPath) ? Category.Application : Category.Personal;
        return new DirContext(cat, -1, false, _dirsWithFileRules.Contains(n));
    }

    /// <summary>Should this directory be skipped (not recursed into) during scanning?</summary>
    public bool ShouldSkipRecursion(ReadOnlySpan<char> name, bool parentIsDriveRoot) =>
        parentIsDriveRoot && _skipAtRoot.Contains(name.ToString());

    public DirContext ClassifyDirectory(string fullPath, ReadOnlySpan<char> name, DirContext parent, bool parentIsDriveRoot)
    {
        if (parent.Category == Category.UserExcluded) return parent;
        var key = fullPath.Length > 0 && fullPath[^1] == _sep ? fullPath.TrimEnd(_sep) : fullPath;
        var hasFileRules = _dirsWithFileRules.Contains(key);
        var inDownloads = parent.InDownloads || (_downloads.Length > 0 && key.Equals(_downloads, StringComparison.OrdinalIgnoreCase));

        if (_exclusions.Count > 0 && _exclusions.Contains(key))
            return new DirContext(Category.UserExcluded, -1, inDownloads, false);

        if (_junkDirExact.TryGetValue(key, out var rule))
            return new DirContext(Category.SystemJunk, rule, inDownloads, hasFileRules);
        foreach (var (regex, prefix, rid) in _junkDirWildcards)
        {
            if (key.Length >= prefix.Length && key.StartsWith(prefix, StringComparison.OrdinalIgnoreCase) && regex.IsMatch(key))
                return new DirContext(Category.SystemJunk, rid, inDownloads, hasFileRules);
        }

        if (parent.Category == Category.SystemJunk) return parent with { HasFileRules = hasFileRules };

        if (_rootExact.TryGetValue(key, out var cat))
            return new DirContext(cat, -1, inDownloads, hasFileRules);
        foreach (var (regex, prefix, c) in _rootWildcards)
        {
            if (key.Length >= prefix.Length && key.StartsWith(prefix, StringComparison.OrdinalIgnoreCase) && regex.IsMatch(key))
                return new DirContext(c, -1, inDownloads, hasFileRules);
        }

        if (parentIsDriveRoot && _skipAtRoot.Contains(name.ToString()))
            return new DirContext(Category.Protected, -1, false, false);

        if (parent.Category is Category.Personal or Category.Application && _appDirNames.Contains(name.ToString()))
            return new DirContext(Category.Application, -1, inDownloads, hasFileRules);

        return parent with { InDownloads = inDownloads, HasFileRules = hasFileRules };
    }

    public (Category Category, short RuleId, FileKind Kind) ClassifyFile(string dirPath, ReadOnlySpan<char> name,
        FileAttributes attributes, DirContext parent, bool parentIsDriveRoot)
    {
        var kind = FileTypes.Detect(name, parent.InDownloads);
        if (parent.Category == Category.UserExcluded) return (Category.UserExcluded, -1, kind);

        if (parent.HasFileRules)
        {
            var full = dirPath.Length > 0 && dirPath[^1] == _sep ? dirPath + name.ToString() : dirPath + _sep + name.ToString();
            if (_junkFileExact.TryGetValue(full, out var fr)) return (Category.SystemJunk, fr, kind);
        }

        if (parentIsDriveRoot && _protectedRootFiles.Contains(name.ToString()))
            return (Category.Protected, -1, FileKind.System);

        if (parent.Category == Category.SystemJunk)
        {
            var rule = Rules.Junk[parent.RuleId];
            if (rule.FilePatterns.Count > 0)
            {
                var match = false;
                foreach (var pat in rule.FilePatterns)
                {
                    if (FileSystemName.MatchesSimpleExpression(pat, name, ignoreCase: true)) { match = true; break; }
                }
                if (!match) return (Category.Application, -1, kind);
            }
            return (Category.SystemJunk, parent.RuleId, kind);
        }

        // Files with the System attribute (desktop.ini, thumbs.db...) are never offered for deletion.
        if ((attributes & FileAttributes.System) != 0) return (Category.Protected, -1, FileKind.System);

        return (parent.Category, -1, kind);
    }

    /// <summary>
    /// Classifies an arbitrary path (used for the safety check right before deleting).
    /// Re-walks every directory level just like the scanner.
    /// </summary>
    public (Category Category, short RuleId) ClassifyPath(string fullPath, bool isDirectory)
    {
        var p = Normalize(fullPath);
        if (p.Length == 0) return (Category.Protected, -1);
        var root = Path.GetPathRoot(fullPath);
        if (string.IsNullOrEmpty(root)) return (Category.Protected, -1);
        var rootNorm = Normalize(root);
        var ctx = ClassifyRoot(root);
        var rest = p.Length > rootNorm.Length ? p[rootNorm.Length..].TrimStart(_sep) : "";
        if (rest.Length == 0) return (Category.Protected, -1); // never delete a drive root
        var segments = rest.Split(_sep, StringSplitOptions.RemoveEmptyEntries);
        var current = rootNorm;
        var lastDir = isDirectory ? segments.Length : segments.Length - 1;
        for (var k = 0; k < lastDir; k++)
        {
            var next = current + _sep + segments[k];
            ctx = ClassifyDirectory(next, segments[k], ctx, k == 0);
            current = next;
        }
        if (isDirectory) return (ctx.Category, ctx.RuleId);
        FileAttributes attrs = 0;
        try { attrs = File.GetAttributes(fullPath); } catch { /* the file may no longer exist */ }
        var (cat, rule, _) = ClassifyFile(current, segments[^1], attrs, ctx, segments.Length == 1);
        return (cat, rule);
    }
}
