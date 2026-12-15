using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Runtime.CompilerServices;
using System.Windows.Media;
using SmartCleaner.Core;
using SmartCleaner.Core.Analysis;
using SmartCleaner.Core.Apps;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Fixes;
using SmartCleaner.Core.Indexing;

namespace SmartCleaner.App;

public abstract class Observable : INotifyPropertyChanged
{
    public event PropertyChangedEventHandler? PropertyChanged;
    protected void Raise([CallerMemberName] string? name = null) => PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));

    protected bool Set<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        Raise(name);
        return true;
    }
}

public static class Brushes2
{
    public static readonly Brush Low = Frozen(0x2E, 0x7D, 0x32);
    public static readonly Brush Medium = Frozen(0xEF, 0x6C, 0x00);
    public static readonly Brush High = Frozen(0xC6, 0x28, 0x28);
    public static readonly Brush GroupA = Frozen(0xFF, 0xFF, 0xFF);
    public static readonly Brush GroupB = Frozen(0xF1, 0xF5, 0xFB);

    public static Brush Risk(RiskLevel r) => r switch { RiskLevel.Low => Low, RiskLevel.Medium => Medium, _ => High };

    private static Brush Frozen(byte r, byte g, byte b)
    {
        var br = new SolidColorBrush(Color.FromRgb(r, g, b));
        br.Freeze();
        return br;
    }
}

public sealed class DriveChoice : Observable
{
    private bool _isChecked;
    public required string Root { get; init; }
    public required string Label { get; init; }
    public bool IsChecked { get => _isChecked; set => Set(ref _isChecked, value); }
    public override string ToString() => Label;
}

/// <summary>One file/folder row (personal, duplicates, suggestions). Reads data lazily from the FileIndex.</summary>
public sealed class FileRow : Observable
{
    private readonly FileIndex _index;
    private readonly HashSet<int> _selection;
    private readonly Action _onSelectionChanged;
    private string? _name, _folder;

    public FileRow(FileIndex index, int i, HashSet<int> selection, Action onSelectionChanged)
    {
        _index = index;
        Index = i;
        _selection = selection;
        _onSelectionChanged = onSelectionChanged;
    }

    public int Index { get; }
    public bool IsChecked
    {
        get => _selection.Contains(Index);
        set
        {
            if (value ? _selection.Add(Index) : _selection.Remove(Index))
            {
                Raise();
                _onSelectionChanged();
            }
        }
    }

    public void RefreshChecked() => Raise(nameof(IsChecked));

    public bool IsDirectory => _index.IsDirectory(Index);
    public string Name => _name ??= (IsDirectory ? "📁 " : "") + _index.Name(Index);
    public string Folder => _folder ??= _index.Parent(Index) >= 0 ? _index.FullPath(_index.Parent(Index)) : "";
    public long Size => _index.Size(Index);
    public string SizeText => Format.Bytes(Size);
    public string KindText => IsDirectory ? "Thư mục" : _index.Kind(Index).ToVietnamese();
    public DateTime LastUsed => new DateTime(_index.LastUsedTicks(Index), DateTimeKind.Utc).ToLocalTime();
    public string LastUsedText => _index.LastUsedTicks(Index) > 0 ? $"{LastUsed:dd/MM/yyyy HH:mm}  ({Format.Age(_index.LastUsedTicks(Index), DateTime.UtcNow)})" : "Không rõ";
    public string SourceText => _index.UsedSource(Index).ToVietnamese();
    public string FullPath => _index.FullPath(Index);
    public string ModifiedText => $"{new DateTime(_index.LastWriteTicks(Index), DateTimeKind.Utc).ToLocalTime():dd/MM/yyyy}";

    // Duplicates
    public int GroupNo { get; init; }
    public Brush GroupBrush => GroupNo % 2 == 0 ? Brushes2.GroupA : Brushes2.GroupB;
}

public sealed class KindSummary
{
    public FileKind? Kind { get; init; }
    public required string Name { get; init; }
    public long Count { get; init; }
    public long Bytes { get; init; }
    public string Detail => $"{Count:N0} tệp · {Format.Bytes(Bytes)}";
}

public sealed class SuggestionRow
{
    public required Suggestion Suggestion { get; init; }
    public string Title => Suggestion.Title;
    public string Description => Suggestion.Description;
    public string SizeText => Format.Bytes(Suggestion.Bytes);
    public string CountText => $"{Suggestion.Items.Count:N0} mục";
    public Brush RiskBrush => Brushes2.Risk(Suggestion.Risk);
    public string RiskText => "Rủi ro: " + Suggestion.Risk.ToVietnamese();
}

public sealed class JunkRow : Observable
{
    private bool _isChecked;
    public required JunkGroup Group { get; init; }
    public bool IsChecked { get => _isChecked; set => Set(ref _isChecked, value); }
    public string Name => Group.Rule.Name;
    public string GroupName => Group.Rule.Group;
    public string Description => Group.Rule.Description + (Group.SkippedYoungBytes > 0 ? $"  (bỏ qua {Format.Bytes(Group.SkippedYoungBytes)} tệp còn mới)" : "");
    public string SizeText => Format.Bytes(Group.Bytes);
    public string CountText => $"{Group.Files.Count:N0} tệp";
    public string RiskText => Group.Rule.Risk.ToVietnamese();
    public Brush RiskBrush => Brushes2.Risk(Group.Rule.Risk);
}

public sealed class CategoryRow
{
    public required string Name { get; init; }
    public required string Description { get; init; }
    public long Bytes { get; init; }
    public long Files { get; init; }
    public double Percent { get; init; }
    public required Brush Brush { get; init; }
    public string SizeText => Format.Bytes(Bytes);
    public string FilesText => $"{Files:N0} tệp";
}

public sealed class FolderRow
{
    public required FileIndex IndexRef { get; init; }
    public int Index { get; init; }
    public double Percent { get; init; }
    public bool IsDirectory => IndexRef.IsDirectory(Index);
    public string Name => (IsDirectory ? "📁 " : "📄 ") + IndexRef.Name(Index) +
                          ((IndexRef.Flags(Index) & EntryFlags.ReparsePoint) != 0 ? "  ↪ (junction)" : "") +
                          ((IndexRef.Flags(Index) & EntryFlags.Inaccessible) != 0 ? "  🔒" : "");
    public string SizeText => Format.Bytes(IndexRef.Size(Index));
    public string PercentText => $"{Percent:0.0}%";
    public string CategoryText => IndexRef.Category(Index).ToVietnamese();
    public string LastUsedText => Format.Age(IndexRef.LastUsedTicks(Index), DateTime.UtcNow);
}

public sealed class FixActionVm
{
    public required FixVm Owner { get; init; }
    public required FixAction Action { get; init; }
    public string Label => Action.Label + (Action.RequiresAdmin ? " 🛡" : "");
    public string Tooltip => Action.Description + $"\nRủi ro: {Action.Risk.ToVietnamese()}" + (Action.RequiresAdmin ? "\nCần quyền Admin" : "");
    public Brush RiskBrush => Brushes2.Risk(Action.Risk);
}

public sealed class FixVm : Observable
{
    private string _summary = "Đang kiểm tra...";
    private string _reclaim = "";
    private bool _highlight;

    public required SystemFix Fix { get; init; }
    public string Title => Fix.Title;
    public string Explanation => Fix.Explanation;
    public ObservableCollection<FixActionVm> Actions { get; } = new();
    public string Summary { get => _summary; set => Set(ref _summary, value); }
    public string ReclaimText { get => _reclaim; set => Set(ref _reclaim, value); }
    public bool Highlight { get => _highlight; set { Set(ref _highlight, value); Raise(nameof(BorderBrush)); } }
    public long SortKey { get; set; }
    public Brush BorderBrush => Highlight ? Brushes2.Medium : System.Windows.Media.Brushes.Gainsboro;
}

public sealed class QuarantineRow
{
    public required string Folder { get; init; }
    public int Count { get; init; }
    public long Bytes { get; init; }
    public string Text => $"{Folder}  –  {Count} mục, {Format.Bytes(Bytes)}";
}

public sealed class AppRow : Observable
{
    private bool _isChecked;
    private readonly Action _onChanged;

    public AppRow(InstalledApp app, Action onChanged)
    {
        App = app;
        _onChanged = onChanged;
    }

    public InstalledApp App { get; }
    public bool IsChecked
    {
        get => _isChecked;
        set
        {
            if (!CanUninstall) value = false;
            if (Set(ref _isChecked, value)) _onChanged();
        }
    }
    public bool CanUninstall => App.CanUninstall;
    public string Name => App.Name + (string.IsNullOrEmpty(App.Version) ? "" : "  " + App.Version);
    public string Publisher => App.Publisher;
    public string CategoryText => App.Category.ToVietnamese();
    public Brush CategoryBrush => App.Category switch
    {
        AppCategory.Bloatware => Brushes2.High,
        AppCategory.Removable => Brushes2.Low,
        AppCategory.Caution => Brushes2.Medium,
        _ => System.Windows.Media.Brushes.Gray,
    };
    public string Reason => App.Reason;
    public string SizeText => App.SizeBytes > 0 ? Format.Bytes(App.SizeBytes) : "–";
    public string LastUsedText => App.LastUsedUtc is { } t ? Format.Age(t.Ticks, DateTime.UtcNow) : "Không rõ";
    public string InstallDateText => App.InstallDate is { } d ? d.ToString("dd/MM/yyyy") : "";
    public string SourceText => App.Source switch
    {
        AppSource.Store => "Store",
        AppSource.Win32User => "Người dùng",
        AppSource.Win32MachineX86 => "Win32 (x86)",
        _ => "Win32",
    };
}
