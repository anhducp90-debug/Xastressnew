using System.Collections.ObjectModel;
using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Threading;
using SmartCleaner.Core;
using SmartCleaner.Core.Analysis;
using SmartCleaner.Core.Apps;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Cleanup;
using SmartCleaner.Core.Fixes;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Platform;
using SmartCleaner.Core.Scanning;
using SmartCleaner.Core.Usage;

namespace SmartCleaner.App;

public partial class MainWindow : Window
{
    private const int MaxRows = 100_000;

    private readonly AppSettings _settings = AppSettings.Load();
    private readonly KnownFolders _folders = KnownFolders.FromEnvironment();
    private readonly ObservableCollection<DriveChoice> _drives = new();
    private readonly ObservableCollection<FixVm> _fixes = new();
    private readonly RuleSet _rules = RuleSet.LoadEffective();
    private Classifier _classifier = null!;
    private CancellationTokenSource? _cts;
    private bool _busy;
    private bool _initializing = true;

    // Results of the latest scan
    private FileIndex? _index;
    private ScanResult? _scan;
    private int[] _personal = Array.Empty<int>();
    private readonly HashSet<int> _removed = new();
    private readonly HashSet<int> _selPersonal = new();
    private readonly HashSet<int> _selDup = new();
    private readonly HashSet<int> _allowAppItems = new();
    private Suggestion? _activeSuggestion;
    private List<FileRow> _personalRows = new();
    private List<FileRow> _dupRows = new();
    private List<JunkRow> _junkRows = new();
    private int _folderCurrent = -1;
    private readonly DispatcherTimer _searchDebounce;

    public MainWindow()
    {
        InitializeComponent();
        _searchDebounce = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(300) };
        _searchDebounce.Tick += (_, _) => { _searchDebounce.Stop(); ApplyPersonalFilter(); };
        AuditLog.LineWritten += line => Dispatcher.BeginInvoke(() => AuditLogBox.AppendText(line + Environment.NewLine));
    }

    // =====================================================================
    // Startup
    // =====================================================================
    private void OnLoaded(object sender, RoutedEventArgs e)
    {
        RebuildClassifier();
        var isAdmin = Elevation.IsAdministrator;
        AdminText.Text = isAdmin ? "Đang chạy với quyền Administrator ✔" : "Chế độ thường – một số tính năng cần quyền Admin";
        AdminButton.Visibility = isAdmin ? Visibility.Collapsed : Visibility.Visible;

        foreach (var d in DriveInfo.GetDrives())
        {
            try
            {
                if (!d.IsReady || d.DriveType is not (DriveType.Fixed or DriveType.Removable)) continue;
                var root = d.RootDirectory.FullName;
                var isSystem = root.TrimEnd('\\').Equals(_folders.SystemDrive, StringComparison.OrdinalIgnoreCase);
                var label = $"{root.TrimEnd('\\')} {(string.IsNullOrEmpty(d.VolumeLabel) ? "" : d.VolumeLabel)} (trống {Format.Bytes(d.AvailableFreeSpace)}/{Format.Bytes(d.TotalSize)})";
                _drives.Add(new DriveChoice { Root = root, Label = label, IsChecked = isSystem });
            }
            catch { }
        }
        DriveList.ItemsSource = _drives;

        var targets = _drives.Where(d => !d.Root.TrimEnd('\\').Equals(_folders.SystemDrive, StringComparison.OrdinalIgnoreCase)).ToList();
        TargetDriveCombo.ItemsSource = targets;
        TargetDriveCombo.SelectedItem = targets.FirstOrDefault(t => t.Root == _settings.TargetDrive)
                                        ?? targets.OrderByDescending(t => SafeFree(t.Root)).FirstOrDefault();

        ModeCombo.SelectedIndex = Math.Clamp(_settings.DeleteMode, 0, 2);
        if (targets.Count == 0 && ModeCombo.SelectedIndex == 0) ModeCombo.SelectedIndex = 1;
        LowPriorityCheck.IsChecked = _settings.LowPriority;
        UseMftCheck.IsChecked = _settings.UseMft;
        AppCategoryCombo.SelectedIndex = 0;
        AppUnusedCombo.SelectedIndex = 0;
        ExclusionsBox.Text = string.Join(Environment.NewLine, _settings.Exclusions);
        AgeCombo.SelectedIndex = 0;
        SizeCombo.SelectedIndex = 0;
        SortCombo.SelectedIndex = 0;
        DupMinSizeCombo.SelectedIndex = 1;
        KnownFolderCombo.ItemsSource = FolderMover.UserFolders.Select(f => f.Name).ToList();
        KnownFolderCombo.SelectedIndex = 0;
        AuditLogBox.Text = AuditLog.ReadToday();
        RefreshQuarantine();

        foreach (var fix in SystemFixes.Build())
        {
            var vm = new FixVm { Fix = fix };
            foreach (var a in fix.Actions) vm.Actions.Add(new FixActionVm { Owner = vm, Action = a });
            _fixes.Add(vm);
        }
        FixList.ItemsSource = _fixes;
        UpdateDriveUsage();
        _initializing = false;
        _ = DetectAllFixesAsync();
        _ = LoadAppsAsync();
    }

    private static long SafeFree(string root)
    {
        try { return new DriveInfo(root).AvailableFreeSpace; } catch { return 0; }
    }

    private void RebuildClassifier()
    {
        _classifier = new Classifier(_rules, _folders, _settings.Exclusions);
    }

    private void OnClosing(object? sender, System.ComponentModel.CancelEventArgs e)
    {
        if (_busy && MessageBox.Show("Đang có thao tác chạy. Thoát và huỷ thao tác?", "SmartCleaner",
                MessageBoxButton.YesNo, MessageBoxImage.Warning) != MessageBoxResult.Yes)
        {
            e.Cancel = true;
            return;
        }
        _cts?.Cancel();
        SaveSettingsFromUi();
    }

    private void SaveSettingsFromUi()
    {
        _settings.LowPriority = LowPriorityCheck.IsChecked == true;
        _settings.UseMft = UseMftCheck.IsChecked == true;
        _settings.DeleteMode = ModeCombo.SelectedIndex;
        _settings.TargetDrive = (TargetDriveCombo.SelectedItem as DriveChoice)?.Root;
        _settings.Save();
    }

    private void OnRestartAdmin(object sender, RoutedEventArgs e)
    {
        SaveSettingsFromUi();
        if (Elevation.RestartAsAdministrator()) Application.Current.Shutdown();
    }

    private void OnModeChanged(object sender, SelectionChangedEventArgs e)
    {
        if (!IsLoaded || _initializing) return;
        if (ModeCombo.SelectedIndex == 0 && TargetDriveCombo.Items.Count == 0)
        {
            MessageBox.Show("Máy không có ổ đĩa thứ hai để cách ly. Hãy cắm ổ USB/ổ cứng ngoài, hoặc chọn 'Xoá vĩnh viễn'.", "SmartCleaner");
        }
    }

    // =====================================================================
    // Busy state helpers
    // =====================================================================
    private CancellationToken BeginBusy(string status)
    {
        _busy = true;
        _cts = new CancellationTokenSource();
        ScanButton.IsEnabled = false;
        CancelButton.IsEnabled = true;
        BusyBar.Visibility = Visibility.Visible;
        BusyBar.IsIndeterminate = true;
        StatusText.Text = status;
        return _cts.Token;
    }

    private void EndBusy(string status)
    {
        _busy = false;
        ScanButton.IsEnabled = true;
        CancelButton.IsEnabled = false;
        BusyBar.IsIndeterminate = false;
        BusyBar.Visibility = Visibility.Hidden;
        StatusText.Text = status;
    }

    private bool EnsureIdle()
    {
        if (!_busy) return true;
        MessageBox.Show("Đang có một thao tác khác chạy, vui lòng đợi hoặc nhấn Dừng.", "SmartCleaner");
        return false;
    }

    private void OnCancel(object sender, RoutedEventArgs e) => _cts?.Cancel();

    private void Log(string line)
    {
        FixLog.AppendText(line + Environment.NewLine);
        FixLog.ScrollToEnd();
    }

    // =====================================================================
    // Scanning
    // =====================================================================
    private async void OnScan(object sender, RoutedEventArgs e)
    {
        if (!EnsureIdle()) return;
        var roots = _drives.Where(d => d.IsChecked).Select(d => d.Root).ToList();
        if (roots.Count == 0)
        {
            MessageBox.Show("Hãy chọn ít nhất một ổ đĩa.", "SmartCleaner");
            return;
        }
        SaveSettingsFromUi();
        RebuildClassifier();
        var ct = BeginBusy("Đang quét...");
        try
        {
            var scanner = new Scanner(_classifier);
            var progress = new Progress<ScanProgress>(p =>
                StatusText.Text = $"Đang quét: {p.Files:N0} tệp, {p.Directories:N0} thư mục, {Format.Bytes(p.Bytes)} – {p.Elapsed.TotalSeconds:0}s – {p.CurrentPath}");
            var result = await scanner.ScanAsync(new ScanOptions
            {
                Roots = roots,
                LowPriority = LowPriorityCheck.IsChecked == true,
                UseMft = UseMftCheck.IsChecked == true,
            }, progress, ct);

            StatusText.Text = "Đang xác định thời gian mở gần nhất (Recent Items, Office MRU, Last Access)...";
            var (matched, accessStatus) = await Task.Run(() =>
            {
                var ev = UsageResolver.Collect(_folders);
                return (UsageResolver.Apply(result.Index, ev), ev.LastAccessStatus);
            }, ct);

            _scan = result;
            _index = result.Index;
            _removed.Clear();
            _selPersonal.Clear();
            _selDup.Clear();
            _allowAppItems.Clear();
            _activeSuggestion = null;
            _dupRows = new List<FileRow>();
            DupGrid.ItemsSource = null;

            await PopulateAfterScanAsync();

            var drives = string.Join(", ", result.DriveTypes.Select(kv => $"{kv.Key.TrimEnd('\\')} ({kv.Value}: " +
                                                                          (result.Methods.TryGetValue(kv.Key, out var m) ? m : "?") + ")"));
            ScanInfoText.Text = $"Đã quét {result.Files:N0} tệp / {result.Directories:N0} thư mục trong {result.Elapsed.TotalSeconds:0.0}s · Ổ: {drives} · " +
                                $"RAM chỉ mục ≈ {Format.Bytes(result.Index.EstimatedMemoryBytes)}" +
                                (result.HardLinks > 0 ? $" · {result.HardLinks:N0} hard link (không tính trùng)" : "") + $" · {accessStatus} · Khớp {matched:N0} tệp với lịch sử mở" +
                                (result.InaccessibleDirectories > 0 ? $" · {result.InaccessibleDirectories:N0} thư mục không có quyền đọc" + (Elevation.IsAdministrator ? "" : " (chạy Admin để quét đầy đủ)") : "");
            EndBusy($"Quét xong: {result.Files:N0} tệp trong {result.Elapsed.TotalSeconds:0.0}s.");
            _ = DetectAllFixesAsync();
            _ = LoadAppsAsync();
        }
        catch (OperationCanceledException)
        {
            EndBusy("Đã dừng quét.");
        }
        catch (Exception ex)
        {
            EndBusy("Lỗi khi quét: " + ex.Message);
            MessageBox.Show(ex.Message, "Lỗi khi quét", MessageBoxButton.OK, MessageBoxImage.Error);
        }
    }

    private async Task PopulateAfterScanAsync()
    {
        var idx = _index!;
        var now = DateTime.UtcNow;
        var (stats, junk, suggestions, personal, largest) = await Task.Run(() =>
        {
            var s = Reports.CategoryStats(idx);
            var j = Reports.JunkGroups(idx, _rules.Junk, now);
            var sg = SuggestionEngine.Build(idx, _folders, now);
            var p = new List<int>();
            for (var i = 0; i < idx.Count; i++)
            {
                if (idx.IsDirectory(i) || idx.Category(i) != Category.Personal) continue;
                if ((idx.Flags(i) & (EntryFlags.CloudPlaceholder | EntryFlags.ReparsePoint | EntryFlags.HardLink)) != 0) continue;
                if (idx.Kind(i) == FileKind.System) continue;
                p.Add(i);
            }
            var l = Reports.LargestFiles(idx, 100);
            return (s, j, sg, p.ToArray(), l);
        });

        _personal = personal;

        // Category overview
        var total = Math.Max(1, stats.Values.Sum(s => s.Bytes));
        CategoryList.ItemsSource = new[]
        {
            (Category.Protected, "Windows, tệp khởi động, pagefile – không được xoá", Brushes2.High),
            (Category.Application, "Phần mềm & dữ liệu ứng dụng – gỡ cài đặt qua Settings nếu không dùng", Brushes2.Medium),
            (Category.SystemJunk, "Bộ đệm, tệp tạm, log – dọn an toàn ở tab Rác hệ thống", Brushes2.Low),
            (Category.Personal, "Tài liệu, ảnh, video, tải về… – xem ở tab Dữ liệu cá nhân", System.Windows.Media.Brushes.SteelBlue as System.Windows.Media.Brush),
            (Category.UserExcluded, "Bạn đã loại trừ khỏi việc dọn dẹp", System.Windows.Media.Brushes.Gray as System.Windows.Media.Brush),
        }.Where(x => stats[x.Item1].Files > 0 || x.Item1 != Category.UserExcluded)
         .Select(x => new CategoryRow
         {
             Name = x.Item1.ToVietnamese(),
             Description = x.Item2,
             Bytes = stats[x.Item1].Bytes,
             Files = stats[x.Item1].Files,
             Percent = 100.0 * stats[x.Item1].Bytes / total,
             Brush = x.Item3,
         }).ToList();

        LargestGrid.ItemsSource = largest.Select(i => new FileRow(idx, i, new HashSet<int>(), () => { })).ToList();
        SuggestionList.ItemsSource = suggestions.Select(s => new SuggestionRow { Suggestion = s }).ToList();

        _junkRows = junk.Select(g => new JunkRow { Group = g, IsChecked = g.Rule.DefaultChecked && g.Bytes > 0 }).ToList();
        JunkGrid.ItemsSource = _junkRows;
        UpdateJunkSummary();

        BuildKindList();
        ApplyPersonalFilter();

        _folderCurrent = -1;
        ShowFolder(-1);
        UpdateDriveUsage();
    }

    // =====================================================================
    // Tab: drive C: & fixes
    // =====================================================================
    private void UpdateDriveUsage()
    {
        var root = _folders.SystemDrive.TrimEnd('\\') + "\\";
        var (total, free) = NativeMethods.GetDiskSpace(root);
        if (total <= 0) return;
        var used = total - free;
        CUsageTitle.Text = $"Ổ hệ thống {root.TrimEnd('\\')}";
        CUsageBar.Value = 100.0 * used / total;
        CUsageBar.Foreground = free < total * 0.1 ? Brushes2.High : free < total * 0.2 ? Brushes2.Medium : Brushes2.Low;
        CUsageText.Text = $"Đã dùng {Format.Bytes(used)} / {Format.Bytes(total)} – còn trống {Format.Bytes(free)} ({100.0 * free / total:0.0}%)";
        if (_index != null && _index.Roots.Any(r => _index.Name(r).TrimEnd('\\').Equals(root.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase)))
        {
            var (u, scanned, unexplained) = SystemFixes.UnexplainedSpace(_index, root);
            CUnexplainedText.Text = unexplained > 1024L * 1024 * 1024
                ? $"⚠ Quét thấy {Format.Bytes(scanned)} trong khi ổ báo đã dùng {Format.Bytes(u)} → {Format.Bytes(unexplained)} KHÔNG nhìn thấy được. " +
                  "Nguyên nhân thường gặp: điểm khôi phục (Shadow Copies), thư mục không có quyền đọc" + (Elevation.IsAdministrator ? "" : " (hãy chạy quyền Admin rồi quét lại)") + ", Reserved Storage, siêu dữ liệu NTFS."
                : $"Dữ liệu quét được ({Format.Bytes(scanned)}) khớp với dung lượng đã dùng – không có phần bị ẩn đáng kể.";
        }
    }

    private FixContext MakeFixContext() => new()
    {
        Folders = _folders,
        Index = _index,
        TargetDrive = (TargetDriveCombo.SelectedItem as DriveChoice)?.Root,
    };

    private async Task DetectAllFixesAsync()
    {
        var ctx = MakeFixContext();
        await Task.WhenAll(_fixes.Select(vm => DetectFixAsync(vm, ctx)));
        // Bring the items that free the most space to the top.
        var ordered = _fixes.OrderByDescending(f => f.SortKey).ToList();
        for (var k = 0; k < ordered.Count; k++)
        {
            var cur = _fixes.IndexOf(ordered[k]);
            if (cur != k) _fixes.Move(cur, k);
        }
    }

    private static async Task DetectFixAsync(FixVm vm, FixContext ctx)
    {
        try
        {
            vm.Summary = "Đang kiểm tra...";
            var st = await Task.Run(() => vm.Fix.Detect(ctx, CancellationToken.None));
            vm.Summary = st.Summary;
            vm.ReclaimText = st.ReclaimableBytes is > 0 ? "~" + Format.Bytes(st.ReclaimableBytes.Value) : "";
            vm.SortKey = st.ReclaimableBytes ?? (st.Applicable ? 1 : 0);
            vm.Highlight = st.ReclaimableBytes is > 2L * 1024 * 1024 * 1024;
        }
        catch (Exception ex)
        {
            vm.Summary = "Không kiểm tra được: " + ex.Message;
        }
    }

    private async void OnRefreshFixes(object sender, RoutedEventArgs e)
    {
        UpdateDriveUsage();
        await DetectAllFixesAsync();
    }

    private void OnOpenStorageSettings(object sender, RoutedEventArgs e) => ShellOpen("ms-settings:storagesense");

    private async void OnFixAction(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.Tag is not FixActionVm a || !EnsureIdle()) return;
        if (a.Action.RequiresAdmin && !Elevation.IsAdministrator)
        {
            if (MessageBox.Show("Thao tác này cần quyền Administrator. Khởi động lại SmartCleaner với quyền Admin?", "Cần quyền Admin",
                    MessageBoxButton.YesNo, MessageBoxImage.Information) == MessageBoxResult.Yes)
                OnRestartAdmin(sender, e);
            return;
        }
        var confirm = a.Action.Confirmation ?? $"Thực hiện: {a.Owner.Title} → {a.Action.Label}?\n\n{a.Action.Description}";
        if (MessageBox.Show(confirm, "Xác nhận", MessageBoxButton.YesNo, a.Action.Risk == RiskLevel.High ? MessageBoxImage.Warning : MessageBoxImage.Question)
            != MessageBoxResult.Yes) return;

        var (_, freeBefore) = NativeMethods.GetDiskSpace(_folders.SystemDrive + "\\");
        var ct = BeginBusy($"Đang chạy: {a.Owner.Title} → {a.Action.Label}...");
        Log($"──── {DateTime.Now:HH:mm:ss}  {a.Owner.Title} → {a.Action.Label}");
        try
        {
            var progress = new Progress<string>(Log);
            await a.Action.Run(MakeFixContext(), progress, ct);
            var (_, freeAfter) = NativeMethods.GetDiskSpace(_folders.SystemDrive + "\\");
            var gained = freeAfter - freeBefore;
            Log(gained > 0 ? $"✔ Hoàn tất – ổ C: có thêm {Format.Bytes(gained)} trống." : "✔ Hoàn tất.");
            EndBusy("Hoàn tất: " + a.Action.Label);
        }
        catch (OperationCanceledException)
        {
            Log("✖ Đã huỷ.");
            EndBusy("Đã huỷ.");
        }
        catch (Exception ex)
        {
            Log("✖ Lỗi: " + ex.Message);
            EndBusy("Lỗi: " + ex.Message);
        }
        UpdateDriveUsage();
        await DetectFixAsync(a.Owner, MakeFixContext());
    }

    // =====================================================================
    // Overview / suggestions
    // =====================================================================
    private void OnOpenSuggestion(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.Tag is not SuggestionRow row) return;
        _activeSuggestion = row.Suggestion;
        if (row.Suggestion.AllowApplicationItems) foreach (var i in row.Suggestion.Items) _allowAppItems.Add(i);
        SuggestionFilterText.Text = $"💡 Gợi ý: {row.Suggestion.Title} – {row.CountText}, {row.SizeText}";
        SuggestionFilterPanel.Visibility = Visibility.Visible;
        Tabs.SelectedIndex = 3;
        ApplyPersonalFilter();
    }

    private void OnClearSuggestion(object sender, RoutedEventArgs e)
    {
        _activeSuggestion = null;
        SuggestionFilterPanel.Visibility = Visibility.Collapsed;
        ApplyPersonalFilter();
    }

    private void OnLargestDoubleClick(object sender, MouseButtonEventArgs e)
    {
        if (LargestGrid.SelectedItem is FileRow r) RevealInExplorer(r.FullPath);
    }

    // =====================================================================
    // Tab: system junk
    // =====================================================================
    private void OnJunkCheck(object sender, RoutedEventArgs e) => UpdateJunkSummary();

    private void UpdateJunkSummary()
    {
        var sel = _junkRows.Where(r => r.IsChecked).ToList();
        var total = _junkRows.Sum(r => r.Group.Bytes);
        JunkSummaryText.Text = $"Đã chọn {sel.Count} mục – {Format.Bytes(sel.Sum(r => r.Group.Bytes))} (tổng có thể dọn: {Format.Bytes(total)})";
    }

    private async void OnCleanJunk(object sender, RoutedEventArgs e)
    {
        if (_index == null || !EnsureIdle()) return;
        var sel = _junkRows.Where(r => r.IsChecked).ToList();
        if (sel.Count == 0) return;
        var bytes = sel.Sum(r => r.Group.Bytes);
        var high = sel.Any(r => r.Group.Rule.Risk == RiskLevel.High);
        if (MessageBox.Show($"Xoá vĩnh viễn {sel.Sum(r => r.Group.Files.Count):N0} tệp rác ({Format.Bytes(bytes)})?" +
                            (high ? "\n\n⚠ Có mục rủi ro CAO được chọn." : ""), "Xác nhận dọn rác",
                MessageBoxButton.YesNo, high ? MessageBoxImage.Warning : MessageBoxImage.Question) != MessageBoxResult.Yes) return;

        var ct = BeginBusy("Đang dọn rác hệ thống...");
        try
        {
            if (RestorePointCheck.IsChecked == true)
            {
                StatusText.Text = "Đang tạo điểm khôi phục...";
                var rc = await Task.Run(() => NativeMethods.CreateRestorePoint("SmartCleaner – trước khi dọn rác"), ct);
                AuditLog.Write(rc == 0 ? "Đã tạo điểm khôi phục" : $"Không tạo được điểm khôi phục (mã {rc})");
            }
            var idx = _index;
            var files = sel.SelectMany(r => r.Group.Files).Where(i => !_removed.Contains(i)).ToList();
            var items = files.Select(i => new CleanupItem
            {
                Path = idx.FullPath(i),
                ExpectedSize = idx.Size(i),
                ExpectedLastWriteTicks = idx.LastWriteTicks(i),
            }).ToList();
            var exec = new CleanupExecutor(_classifier);
            var progress = new Progress<CleanupProgress>(p => StatusText.Text = $"Đang dọn {p.Done:N0}/{p.Total:N0}: {p.Current}");
            var result = await exec.ExecuteAsync(items, CleanupMode.Permanent, null, progress, ct);
            var done = new HashSet<string>(result.SucceededPaths, StringComparer.OrdinalIgnoreCase);
            var deleted = files.Where(i => done.Contains(idx.FullPath(i))).ToList();
            foreach (var i in deleted) _removed.Add(i);
            await Task.Run(() => CleanupExecutor.PruneEmptyJunkDirectories(idx, deleted));
            RefreshJunkAfterRemoval();
            EndBusy($"Đã dọn {result.Succeeded:N0} tệp, giải phóng {Format.Bytes(result.FreedBytes)}.");
            ShowCleanupResult(result);
        }
        catch (OperationCanceledException) { EndBusy("Đã huỷ."); }
        catch (Exception ex) { EndBusy("Lỗi: " + ex.Message); MessageBox.Show(ex.Message, "Lỗi"); }
        UpdateDriveUsage();
    }

    private void RefreshJunkAfterRemoval()
    {
        if (_index == null) return;
        var idx = _index;
        foreach (var row in _junkRows)
        {
            row.Group.Files.RemoveAll(_removed.Contains);
            row.Group.Bytes = row.Group.Files.Sum(idx.Size);
        }
        _junkRows = _junkRows.Select(r => new JunkRow { Group = r.Group, IsChecked = false }).ToList();
        JunkGrid.ItemsSource = _junkRows;
        UpdateJunkSummary();
    }

    private void ShowCleanupResult(CleanupResult r)
    {
        var msg = $"Thành công: {r.Succeeded:N0}\nGiải phóng: {Format.Bytes(r.FreedBytes)}\nLỗi (đang được dùng/không có quyền): {r.Failed:N0}\nBỏ qua vì lý do an toàn: {r.SkippedBySafety:N0}";
        if (r.QuarantineFolder != null) msg += $"\n\nĐã cách ly tại:\n{r.QuarantineFolder}\n(khôi phục ở tab Nhật ký & Cài đặt)";
        if (r.Errors.Count > 0) msg += "\n\nMột số chi tiết:\n" + string.Join("\n", r.Errors.Take(12));
        MessageBox.Show(msg, "Kết quả", MessageBoxButton.OK, r.Failed > 0 ? MessageBoxImage.Warning : MessageBoxImage.Information);
        RefreshQuarantine();
    }

    // =====================================================================
    // Tab: personal data
    // =====================================================================
    private void BuildKindList()
    {
        if (_index == null) return;
        var idx = _index;
        var groups = _personal.GroupBy(idx.Kind).Select(g => new KindSummary
        {
            Kind = g.Key,
            Name = g.Key.ToVietnamese(),
            Count = g.Count(),
            Bytes = g.Sum(idx.Size),
        }).OrderByDescending(k => k.Bytes).ToList();
        groups.Insert(0, new KindSummary { Kind = null, Name = "Tất cả", Count = _personal.Length, Bytes = _personal.Sum(idx.Size) });
        KindList.ItemsSource = groups;
        KindList.SelectedIndex = 0;
    }

    private void OnSearchChanged(object sender, TextChangedEventArgs e)
    {
        _searchDebounce.Stop();
        _searchDebounce.Start();
    }

    private void OnPersonalFilterChanged(object sender, SelectionChangedEventArgs e)
    {
        if (IsLoaded) ApplyPersonalFilter();
    }

    private void ApplyPersonalFilter()
    {
        if (_index == null) return;
        var idx = _index;
        var kind = (KindList.SelectedItem as KindSummary)?.Kind;
        var search = SearchBox.Text.Trim();
        var minAgeDays = AgeCombo.SelectedIndex switch { 1 => 30, 2 => 90, 3 => 180, 4 => 365, 5 => 730, _ => 0 };
        var minSize = SizeCombo.SelectedIndex switch { 1 => 1L << 20, 2 => 10L << 20, 3 => 100L << 20, 4 => 1L << 30, _ => 0 };
        var now = DateTime.UtcNow.Ticks;
        IEnumerable<int> source = _activeSuggestion?.Items ?? (IEnumerable<int>)_personal;

        var list = new List<int>();
        foreach (var i in source)
        {
            if (_removed.Contains(i)) continue;
            if (kind != null && _activeSuggestion == null && idx.Kind(i) != kind) continue;
            if (minSize > 0 && idx.Size(i) < minSize) continue;
            if (minAgeDays > 0 && (now - idx.LastUsedTicks(i)) / TimeSpan.TicksPerDay < minAgeDays) continue;
            if (search.Length > 0 && !idx.NameSpan(i).Contains(search, StringComparison.OrdinalIgnoreCase)) continue;
            list.Add(i);
        }

        switch (SortCombo.SelectedIndex)
        {
            case 1: list.Sort((a, b) => idx.LastUsedTicks(b).CompareTo(idx.LastUsedTicks(a))); break;
            case 2: list.Sort((a, b) => idx.Size(b).CompareTo(idx.Size(a))); break;
            case 3: list.Sort((a, b) => idx.NameSpan(a).CompareTo(idx.NameSpan(b), StringComparison.OrdinalIgnoreCase)); break;
            default: list.Sort((a, b) => idx.LastUsedTicks(a).CompareTo(idx.LastUsedTicks(b))); break;
        }

        var total = list.Count;
        var totalBytes = list.Sum(idx.Size);
        if (list.Count > MaxRows) list.RemoveRange(MaxRows, list.Count - MaxRows);
        _personalRows = list.Select(i => new FileRow(idx, i, _selPersonal, UpdatePersonalSelection)).ToList();
        PersonalGrid.ItemsSource = _personalRows;
        PersonalInfoText.Text = $"{total:N0} mục khớp bộ lọc ({Format.Bytes(totalBytes)})" +
                                (total > MaxRows ? $" – hiển thị {MaxRows:N0} mục đầu, hãy lọc thêm" : "");
        UpdatePersonalSelection();
    }

    private void UpdatePersonalSelection()
    {
        if (_index == null) return;
        var idx = _index;
        PersonalSelectionText.Text = _selPersonal.Count == 0 ? "Chưa chọn mục nào"
            : $"Đã chọn {_selPersonal.Count:N0} mục – {Format.Bytes(_selPersonal.Sum(idx.Size))}";
    }

    private void OnPersonalSelectAll(object sender, RoutedEventArgs e)
    {
        foreach (var r in _personalRows) _selPersonal.Add(r.Index);
        foreach (var r in _personalRows) r.RefreshChecked();
        UpdatePersonalSelection();
    }

    private void OnPersonalSelectNone(object sender, RoutedEventArgs e)
    {
        _selPersonal.Clear();
        foreach (var r in _personalRows) r.RefreshChecked();
        UpdatePersonalSelection();
    }

    private void OnPersonalOpen(object sender, RoutedEventArgs e)
    {
        if (PersonalGrid.SelectedItem is FileRow r) ShellOpen(r.FullPath);
    }

    private void OnPersonalOpenFolder(object sender, RoutedEventArgs e)
    {
        if (PersonalGrid.SelectedItem is FileRow r) RevealInExplorer(r.FullPath);
    }

    private void OnPersonalDoubleClick(object sender, MouseButtonEventArgs e)
    {
        if (PersonalGrid.SelectedItem is FileRow r) RevealInExplorer(r.FullPath);
    }

    private async void OnPersonalDelete(object sender, RoutedEventArgs e)
    {
        await DeleteSelectionAsync(_selPersonal);
        ApplyPersonalFilter();
    }

    /// <summary>Handles the selected items according to the mode chosen in the header (quarantine / delete / recycle bin).</summary>
    private async Task DeleteSelectionAsync(HashSet<int> selection)
    {
        if (_index == null || selection.Count == 0 || !EnsureIdle()) return;
        var idx = _index;
        var mode = ModeCombo.SelectedIndex switch { 1 => CleanupMode.Permanent, 2 => CleanupMode.RecycleBin, _ => CleanupMode.QuarantineToOtherDrive };
        var target = (TargetDriveCombo.SelectedItem as DriveChoice)?.Root;
        if (mode == CleanupMode.QuarantineToOtherDrive && target == null)
        {
            MessageBox.Show("Chưa có ổ đích để cách ly. Hãy chọn 'Ổ đích' ở góc trên, hoặc đổi chế độ sang 'Xoá vĩnh viễn'.", "SmartCleaner");
            return;
        }
        var bytes = selection.Sum(idx.Size);
        if (mode == CleanupMode.QuarantineToOtherDrive && SafeFree(target!) < bytes + (512L << 20))
        {
            MessageBox.Show($"Ổ đích {target} không đủ chỗ trống ({Format.Bytes(SafeFree(target!))}) cho {Format.Bytes(bytes)}.", "SmartCleaner");
            return;
        }
        var modeText = mode switch
        {
            CleanupMode.Permanent => "XOÁ VĨNH VIỄN (không thể khôi phục)",
            CleanupMode.RecycleBin => "chuyển vào Thùng rác (lưu ý: ổ C: chỉ được giải phóng sau khi làm trống Thùng rác)",
            _ => $"CÁCH LY sang {target} (có thể khôi phục)",
        };
        if (MessageBox.Show($"{selection.Count:N0} mục – {Format.Bytes(bytes)} sẽ được {modeText}.\n\nTiếp tục?", "Xác nhận",
                MessageBoxButton.YesNo, mode == CleanupMode.Permanent ? MessageBoxImage.Warning : MessageBoxImage.Question) != MessageBoxResult.Yes)
            return;

        var ct = BeginBusy("Đang xử lý...");
        try
        {
            var indices = selection.ToList();
            var items = indices.Select(i => new CleanupItem
            {
                Path = idx.FullPath(i),
                IsDirectory = idx.IsDirectory(i),
                ExpectedSize = idx.Size(i),
                ExpectedLastWriteTicks = idx.IsDirectory(i) ? 0 : idx.LastWriteTicks(i),
                AllowApplicationCategory = _allowAppItems.Contains(i),
            }).ToList();
            var exec = new CleanupExecutor(_classifier);
            var progress = new Progress<CleanupProgress>(p => StatusText.Text = $"Đang xử lý {p.Done:N0}/{p.Total:N0}: {p.Current}");
            var result = await exec.ExecuteAsync(items, mode, target, progress, ct);
            var done = new HashSet<string>(result.SucceededPaths, StringComparer.OrdinalIgnoreCase);
            foreach (var i in indices.Where(i => done.Contains(idx.FullPath(i))))
            {
                _removed.Add(i);
                selection.Remove(i);
            }
            EndBusy($"Đã xử lý {result.Succeeded:N0} mục – {Format.Bytes(result.FreedBytes)}.");
            ShowCleanupResult(result);
        }
        catch (OperationCanceledException) { EndBusy("Đã huỷ."); }
        catch (Exception ex) { EndBusy("Lỗi: " + ex.Message); MessageBox.Show(ex.Message, "Lỗi"); }
        UpdateDriveUsage();
    }

    // =====================================================================
    // Tab: duplicates
    // =====================================================================
    private async void OnFindDuplicates(object sender, RoutedEventArgs e)
    {
        if (_index == null) { MessageBox.Show("Hãy quét trước.", "SmartCleaner"); return; }
        if (!EnsureIdle()) return;
        var idx = _index;
        var minSize = DupMinSizeCombo.SelectedIndex switch { 0 => 100L << 10, 2 => 10L << 20, 3 => 100L << 20, _ => 1L << 20 };
        var ct = BeginBusy("Đang tìm tệp trùng lặp...");
        try
        {
            var progress = new Progress<DuplicateProgress>(p => StatusText.Text = $"Trùng lặp – {p.Stage}: {p.Done:N0}/{p.Total:N0}");
            var groups = await DuplicateFinder.FindAsync(idx, _personal.Where(i => !_removed.Contains(i)), minSize, progress, ct);
            _selDup.Clear();
            var rows = new List<FileRow>();
            var no = 0;
            foreach (var g in groups)
            {
                no++;
                foreach (var i in g.Files.OrderByDescending(idx.LastUsedTicks))
                    rows.Add(new FileRow(idx, i, _selDup, UpdateDupSelection) { GroupNo = no });
            }
            _dupRows = rows;
            DupGrid.ItemsSource = _dupRows;
            DupInfoText.Text = $"{groups.Count:N0} nhóm trùng lặp – có thể giải phóng {Format.Bytes(groups.Sum(g => g.WastedBytes))}";
            UpdateDupSelection();
            EndBusy("Tìm trùng lặp xong.");
        }
        catch (OperationCanceledException) { EndBusy("Đã huỷ."); }
        catch (Exception ex) { EndBusy("Lỗi: " + ex.Message); }
    }

    private void UpdateDupSelection()
    {
        if (_index == null) return;
        var idx = _index;
        DupSelectionText.Text = _selDup.Count == 0 ? "Chưa chọn mục nào" : $"Đã chọn {_selDup.Count:N0} tệp – {Format.Bytes(_selDup.Sum(idx.Size))}";
    }

    private void OnDupAutoSelect(object sender, RoutedEventArgs e)
    {
        _selDup.Clear();
        // Rows are already sorted by most-recently-used within each group: keep the first one, select the rest.
        foreach (var g in _dupRows.GroupBy(r => r.GroupNo))
            foreach (var r in g.Skip(1)) _selDup.Add(r.Index);
        foreach (var r in _dupRows) r.RefreshChecked();
        UpdateDupSelection();
    }

    private void OnDupSelectNone(object sender, RoutedEventArgs e)
    {
        _selDup.Clear();
        foreach (var r in _dupRows) r.RefreshChecked();
        UpdateDupSelection();
    }

    private void OnDupOpenFolder(object sender, RoutedEventArgs e)
    {
        if (DupGrid.SelectedItem is FileRow r) RevealInExplorer(r.FullPath);
    }

    private async void OnDupDelete(object sender, RoutedEventArgs e)
    {
        // Safety: never delete every copy in a group.
        foreach (var g in _dupRows.GroupBy(r => r.GroupNo))
        {
            if (g.All(r => _selDup.Contains(r.Index)))
            {
                MessageBox.Show($"Nhóm {g.Key}: bạn đang chọn TẤT CẢ các bản sao. Hãy giữ lại ít nhất một bản.", "SmartCleaner",
                    MessageBoxButton.OK, MessageBoxImage.Warning);
                return;
            }
        }
        await DeleteSelectionAsync(_selDup);
        _dupRows = _dupRows.Where(r => !_removed.Contains(r.Index)).ToList();
        DupGrid.ItemsSource = _dupRows;
        UpdateDupSelection();
    }

    // =====================================================================
    // Tab: large folders
    // =====================================================================
    private void ShowFolder(int dir)
    {
        if (_index == null) return;
        var idx = _index;
        _folderCurrent = dir;
        List<int> children;
        long parentSize;
        if (dir < 0)
        {
            children = idx.Roots.ToList();
            parentSize = Math.Max(1, children.Sum(idx.Size));
            FolderPathText.Text = "Các ổ đã quét";
        }
        else
        {
            children = Reports.LargestChildren(idx, dir, 500).Where(c => !_removed.Contains(c)).ToList();
            parentSize = Math.Max(1, idx.Size(dir));
            FolderPathText.Text = $"{idx.FullPath(dir)}  –  {Format.Bytes(idx.Size(dir))}";
        }
        FolderGrid.ItemsSource = children.Select(c => new FolderRow { IndexRef = idx, Index = c, Percent = 100.0 * idx.Size(c) / parentSize }).ToList();
    }

    private void OnFolderDoubleClick(object sender, MouseButtonEventArgs e)
    {
        if (FolderGrid.SelectedItem is FolderRow r && r.IsDirectory && (_index!.Flags(r.Index) & EntryFlags.ReparsePoint) == 0) ShowFolder(r.Index);
    }

    private void OnFolderUp(object sender, RoutedEventArgs e)
    {
        if (_index == null || _folderCurrent < 0) return;
        ShowFolder(_index.Parent(_folderCurrent));
    }

    private void OnFolderHome(object sender, RoutedEventArgs e) => ShowFolder(-1);

    private void OnFolderOpen(object sender, RoutedEventArgs e)
    {
        if (_index == null) return;
        if (FolderGrid.SelectedItem is FolderRow r) RevealInExplorer(_index.FullPath(r.Index));
        else if (_folderCurrent >= 0) ShellOpen(_index.FullPath(_folderCurrent));
    }

    private async void OnFolderDelete(object sender, RoutedEventArgs e)
    {
        if (_index == null || FolderGrid.SelectedItem is not FolderRow r) return;
        var cat = _index.Category(r.Index);
        if (cat != Category.Personal && cat != Category.SystemJunk)
        {
            MessageBox.Show($"Mục này thuộc nhóm \"{cat.ToVietnamese()}\" nên không thể xoá thủ công ở đây.\n\n" +
                            "• Phần mềm: hãy gỡ cài đặt qua Settings → Apps.\n• Thư mục lớn của ứng dụng: dùng 'Di chuyển sang ổ đích + tạo junction'.",
                "SmartCleaner", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var sel = new HashSet<int> { r.Index };
        await DeleteSelectionAsync(sel);
        ShowFolder(_folderCurrent);
    }

    private async void OnFolderMove(object sender, RoutedEventArgs e)
    {
        if (_index == null || FolderGrid.SelectedItem is not FolderRow r || !r.IsDirectory || !EnsureIdle()) return;
        var idx = _index;
        var cat = idx.Category(r.Index);
        var src = idx.FullPath(r.Index);
        if (cat is Category.Protected or Category.UserExcluded || IsCriticalFolder(src))
        {
            MessageBox.Show("Không thể di chuyển thư mục hệ thống quan trọng này.", "SmartCleaner", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }
        var target = (TargetDriveCombo.SelectedItem as DriveChoice)?.Root;
        if (target == null) { MessageBox.Show("Hãy chọn 'Ổ đích' ở góc trên.", "SmartCleaner"); return; }
        var size = idx.Size(r.Index);
        if (SafeFree(target) < size + (1L << 30)) { MessageBox.Show($"Ổ {target} không đủ chỗ trống.", "SmartCleaner"); return; }
        var dest = Path.Combine(target, "SmartCleaner.Moved", src.Substring(Path.GetPathRoot(src)!.Length));
        if (MessageBox.Show($"Di chuyển:\n{src}\n→ {dest}\n({Format.Bytes(size)})\n\nỞ vị trí cũ sẽ có một junction trỏ tới vị trí mới nên ứng dụng vẫn hoạt động bình thường.\n" +
                            "⚠ Hãy ĐÓNG ứng dụng đang dùng thư mục này trước khi tiếp tục. Không rút ổ đích ra khỏi máy sau khi di chuyển.",
                "Xác nhận di chuyển", MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes) return;

        var ct = BeginBusy("Đang di chuyển thư mục...");
        Tabs.SelectedIndex = 0;
        Log($"──── {DateTime.Now:HH:mm:ss}  Di chuyển {src}");
        try
        {
            await FolderMover.MoveWithJunctionAsync(src, dest, new Progress<string>(Log), ct);
            EndBusy("Đã di chuyển " + src);
        }
        catch (Exception ex)
        {
            Log("✖ " + ex.Message);
            EndBusy("Lỗi: " + ex.Message);
        }
        UpdateDriveUsage();
    }

    private bool IsCriticalFolder(string path)
    {
        var p = path.TrimEnd('\\');
        string[] critical = { _folders.WindowsDir, _folders.ProgramFiles, _folders.ProgramFilesX86, _folders.ProgramData, _folders.UsersRoot,
            _folders.UserProfile, _folders.LocalAppData, _folders.RoamingAppData, Path.GetDirectoryName(_folders.LocalAppData) ?? "" };
        return p.Length <= 3 || critical.Any(c => c.Length > 0 && (p.Equals(c, StringComparison.OrdinalIgnoreCase)
                                                                   || c.StartsWith(p + "\\", StringComparison.OrdinalIgnoreCase)));
    }

    private async void OnMoveKnownFolder(object sender, RoutedEventArgs e)
    {
        if (!EnsureIdle() || KnownFolderCombo.SelectedIndex < 0) return;
        var folder = FolderMover.UserFolders[KnownFolderCombo.SelectedIndex];
        var target = (TargetDriveCombo.SelectedItem as DriveChoice)?.Root;
        if (target == null) { MessageBox.Show("Hãy chọn 'Ổ đích' ở góc trên.", "SmartCleaner"); return; }
        var current = FolderMover.GetKnownFolderPath(folder.Id) ?? "?";
        var userName = Path.GetFileName(_folders.UserProfile);
        var dest = Path.Combine(target, "Users", userName, folder.Name);
        if (MessageBox.Show($"Chuyển thư mục {folder.Name}:\n{current}\n→ {dest}\n\nWindows sẽ dùng vị trí mới cho thư mục này (giống tab Location trong Properties).",
                "Xác nhận", MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes) return;
        var ct = BeginBusy($"Đang chuyển {folder.Name}...");
        Tabs.SelectedIndex = 0;
        Log($"──── {DateTime.Now:HH:mm:ss}  Chuyển {folder.Name}");
        try
        {
            await FolderMover.MoveKnownFolderAsync(folder, dest, new Progress<string>(Log), ct);
            EndBusy($"Đã chuyển {folder.Name} sang {dest}");
        }
        catch (Exception ex)
        {
            Log("✖ " + ex.Message);
            EndBusy("Lỗi: " + ex.Message);
        }
        UpdateDriveUsage();
    }

    // =====================================================================
    // Tab: apps
    // =====================================================================
    private List<AppRow> _appRows = new();
    private bool _appsLoading;

    private async Task LoadAppsAsync()
    {
        if (_appsLoading) return;
        _appsLoading = true;
        AppInfoText.Text = "Đang tải danh sách ứng dụng...";
        try
        {
            var apps = await AppInventory.LoadAsync(_index, includeStore: true, CancellationToken.None);
            _appRows = apps.Select(a => new AppRow(a, UpdateAppSelection)).ToList();
            var bloat = apps.Where(a => a.Category == AppCategory.Bloatware).ToList();
            AppInfoText.Text = $"{apps.Count} ứng dụng · {bloat.Count} app rác ({Format.Bytes(bloat.Sum(a => a.SizeBytes))}) · " +
                               $"{apps.Count(a => a.Category == AppCategory.System)} thành phần hệ thống được bảo vệ" +
                               (Elevation.IsAdministrator ? "" : " · chạy Admin để biết 'Chạy lần cuối' (Prefetch)");
            ApplyAppFilter();
        }
        catch (Exception ex)
        {
            AppInfoText.Text = "Không tải được danh sách: " + ex.Message;
        }
        finally
        {
            _appsLoading = false;
        }
    }

    private void OnLoadApps(object sender, RoutedEventArgs e) => _ = LoadAppsAsync();

    private void OnAppFilterChanged(object sender, SelectionChangedEventArgs e)
    {
        if (IsLoaded) ApplyAppFilter();
    }

    private void OnAppFilterTextChanged(object sender, TextChangedEventArgs e)
    {
        if (IsLoaded) ApplyAppFilter();
    }

    private void OnAppFilterClick(object sender, RoutedEventArgs e) => ApplyAppFilter();

    private void ApplyAppFilter()
    {
        var cat = AppCategoryCombo.SelectedIndex switch
        {
            1 => (AppCategory?)AppCategory.Bloatware,
            2 => AppCategory.Removable,
            3 => AppCategory.Caution,
            4 => AppCategory.System,
            _ => null,
        };
        var unusedDays = AppUnusedCombo.SelectedIndex switch { 1 => 90, 2 => 180, 3 => 365, _ => 0 };
        var search = AppSearchBox.Text.Trim();
        var store = AppShowStoreCheck.IsChecked == true;
        var now = DateTime.UtcNow;
        AppGrid.ItemsSource = _appRows.Where(r =>
                (cat == null ? r.App.Category != AppCategory.System || AppCategoryCombo.SelectedIndex == 0 : r.App.Category == cat) &&
                (store || r.App.Source != AppSource.Store) &&
                (unusedDays == 0 || r.App.LastUsedUtc == null || (now - r.App.LastUsedUtc.Value).TotalDays > unusedDays) &&
                (search.Length == 0 || r.App.Name.Contains(search, StringComparison.OrdinalIgnoreCase) || r.App.Publisher.Contains(search, StringComparison.OrdinalIgnoreCase)))
            .ToList();
        UpdateAppSelection();
    }

    private void OnAppCheck(object sender, RoutedEventArgs e) => UpdateAppSelection();

    private void UpdateAppSelection()
    {
        var sel = _appRows.Where(r => r.IsChecked).ToList();
        AppSelectionText.Text = sel.Count == 0 ? "Chưa chọn ứng dụng nào" : $"Đã chọn {sel.Count} ứng dụng – khoảng {Format.Bytes(sel.Sum(r => r.App.SizeBytes))}";
    }

    private void OnAppSelectBloat(object sender, RoutedEventArgs e)
    {
        foreach (var r in _appRows) r.IsChecked = r.App.Category == AppCategory.Bloatware && r.CanUninstall;
        UpdateAppSelection();
    }

    private void OnAppSelectNone(object sender, RoutedEventArgs e)
    {
        foreach (var r in _appRows) r.IsChecked = false;
        UpdateAppSelection();
    }

    private void OnAppOpenLocation(object sender, RoutedEventArgs e)
    {
        if (AppGrid.SelectedItem is AppRow r && r.App.InstallLocation is { } p && Directory.Exists(p)) ShellOpen(p);
    }

    private void OnAppOpenSettings(object sender, RoutedEventArgs e) => ShellOpen("ms-settings:appsfeatures");

    private void AppLogLine(string line)
    {
        AppLog.AppendText(line + Environment.NewLine);
        AppLog.ScrollToEnd();
    }

    private async void OnAppUninstall(object sender, RoutedEventArgs e)
    {
        if (!EnsureIdle()) return;
        var selected = _appRows.Where(r => r.IsChecked && r.CanUninstall).Select(r => r.App).ToList();
        if (selected.Count == 0) return;
        var caution = selected.Where(a => a.Category == AppCategory.Caution).ToList();
        var needsAdmin = selected.Any(a => a.Source is AppSource.Win32Machine or AppSource.Win32MachineX86) && !Elevation.IsAdministrator;
        var msg = $"Gỡ {selected.Count} ứng dụng:\n\n" + string.Join("\n", selected.Take(25).Select(a => $"• {a.Name} ({a.Category.ToVietnamese()})")) +
                  (selected.Count > 25 ? $"\n… và {selected.Count - 25} ứng dụng khác" : "") +
                  (caution.Count > 0 ? $"\n\n⚠ {caution.Count} ứng dụng thuộc nhóm CÂN NHẮC (driver/bảo mật/thành phần dùng chung). Hãy chắc chắn bạn không còn cần chúng." : "") +
                  (needsAdmin ? "\n\nℹ Một số ứng dụng cài cho toàn máy – Windows có thể hỏi quyền Admin (UAC)." : "") +
                  "\n\nTiếp tục?";
        if (MessageBox.Show(msg, "Xác nhận gỡ ứng dụng", MessageBoxButton.YesNo, caution.Count > 0 ? MessageBoxImage.Warning : MessageBoxImage.Question) != MessageBoxResult.Yes)
            return;

        var ct = BeginBusy("Đang gỡ ứng dụng...");
        var leftovers = new List<string>();
        int ok = 0, fail = 0;
        try
        {
            if (AppRestorePointCheck.IsChecked == true)
            {
                AppLogLine("Đang tạo điểm khôi phục...");
                var rc = await Task.Run(() => NativeMethods.CreateRestorePoint("SmartCleaner – trước khi gỡ ứng dụng"), ct);
                AppLogLine(rc == 0 ? "✔ Đã tạo điểm khôi phục." : $"Không tạo được điểm khôi phục (mã {rc}).");
            }
            var log = new Progress<string>(AppLogLine);
            for (var k = 0; k < selected.Count; k++)
            {
                var app = selected[k];
                StatusText.Text = $"Đang gỡ {k + 1}/{selected.Count}: {app.Name}";
                AppLogLine($"──── {app.Name}");
                var r = await AppUninstaller.UninstallAsync(app, AppSilentCheck.IsChecked == true, AppDeprovisionCheck.IsChecked == true, log, ct);
                AppLogLine((r.Success ? "✔ " : "✖ ") + r.Message);
                if (r.Success) { ok++; leftovers.AddRange(r.Leftovers); } else fail++;
            }
            EndBusy($"Đã gỡ {ok} ứng dụng, lỗi {fail}.");
        }
        catch (OperationCanceledException) { EndBusy("Đã huỷ."); AppLogLine("✖ Đã huỷ."); }
        catch (Exception ex) { EndBusy("Lỗi: " + ex.Message); AppLogLine("✖ " + ex.Message); }

        if (leftovers.Count > 0 && AppLeftoverCheck.IsChecked == true)
        {
            var sizes = leftovers.Select(p => (Path: p, Size: SafeDirSize(p))).ToList();
            if (MessageBox.Show("Các thư mục còn sót lại sau khi gỡ:\n\n" + string.Join("\n", sizes.Select(x => $"• {x.Path} ({Format.Bytes(x.Size)})")) +
                                "\n\nXử lý (theo chế độ đã chọn ở góc trên)?", "Dọn phần còn sót", MessageBoxButton.YesNo, MessageBoxImage.Question) == MessageBoxResult.Yes)
            {
                var mode = ModeCombo.SelectedIndex switch { 1 => CleanupMode.Permanent, 2 => CleanupMode.RecycleBin, _ => CleanupMode.QuarantineToOtherDrive };
                var target = (TargetDriveCombo.SelectedItem as DriveChoice)?.Root;
                if (mode == CleanupMode.QuarantineToOtherDrive && target == null) mode = CleanupMode.Permanent;
                var items = sizes.Select(x => new CleanupItem { Path = x.Path, IsDirectory = true, ExpectedSize = x.Size, AllowApplicationCategory = true }).ToList();
                var ct2 = BeginBusy("Đang dọn phần còn sót...");
                try
                {
                    var res = await new CleanupExecutor(_classifier).ExecuteAsync(items, mode, target, null, ct2);
                    EndBusy($"Đã dọn {res.Succeeded} thư mục còn sót – {Format.Bytes(res.FreedBytes)}.");
                    ShowCleanupResult(res);
                }
                catch (Exception ex) { EndBusy("Lỗi: " + ex.Message); }
            }
        }
        UpdateDriveUsage();
        await LoadAppsAsync();
    }

    private static long SafeDirSize(string path)
    {
        try
        {
            return new DirectoryInfo(path).EnumerateFiles("*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true, AttributesToSkip = 0 })
                .Sum(f => f.Length);
        }
        catch { return 0; }
    }

    // =====================================================================
    // Tab: log & settings
    // =====================================================================
    private void RefreshQuarantine()
    {
        try
        {
            QuarantineList.ItemsSource = CleanupExecutor.ListQuarantine()
                .Select(q => new QuarantineRow { Folder = q.Folder, Count = q.Entries.Count, Bytes = q.Entries.Sum(x => x.Size) }).ToList();
        }
        catch { }
    }

    private void OnRefreshQuarantine(object sender, RoutedEventArgs e) => RefreshQuarantine();

    private async void OnRestoreQuarantine(object sender, RoutedEventArgs e)
    {
        if (QuarantineList.SelectedItem is not QuarantineRow q || !EnsureIdle()) return;
        if (MessageBox.Show($"Khôi phục {q.Count} mục về vị trí ban đầu?", "Khôi phục", MessageBoxButton.YesNo) != MessageBoxResult.Yes) return;
        BeginBusy("Đang khôi phục...");
        try
        {
            var (ok, fail) = await Task.Run(() => CleanupExecutor.RestoreQuarantine(q.Folder));
            EndBusy($"Đã khôi phục {ok} mục, lỗi {fail}.");
            MessageBox.Show($"Đã khôi phục {ok} mục, lỗi {fail}.\nHãy quét lại để cập nhật danh sách.", "Khôi phục");
        }
        catch (Exception ex) { EndBusy("Lỗi: " + ex.Message); }
        RefreshQuarantine();
        UpdateDriveUsage();
    }

    private void OnPurgeQuarantine(object sender, RoutedEventArgs e)
    {
        if (QuarantineList.SelectedItem is not QuarantineRow q) return;
        if (MessageBox.Show($"Xoá vĩnh viễn phiên cách ly này ({Format.Bytes(q.Bytes)})? Không thể khôi phục.", "Xác nhận",
                MessageBoxButton.YesNo, MessageBoxImage.Warning) != MessageBoxResult.Yes) return;
        try
        {
            CleanupExecutor.DeleteDirectoryNoFollow(q.Folder);
            AuditLog.Write("XOÁ PHIÊN CÁCH LY " + q.Folder);
        }
        catch (Exception ex) { MessageBox.Show(ex.Message, "Lỗi"); }
        RefreshQuarantine();
    }

    private void OnOpenQuarantine(object sender, RoutedEventArgs e)
    {
        if (QuarantineList.SelectedItem is QuarantineRow q) ShellOpen(q.Folder);
    }

    private void OnSaveSettings(object sender, RoutedEventArgs e)
    {
        _settings.Exclusions = ExclusionsBox.Text.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).ToList();
        SaveSettingsFromUi();
        RebuildClassifier();
        MessageBox.Show("Đã lưu. Danh sách loại trừ sẽ áp dụng cho lần quét tiếp theo.", "SmartCleaner");
    }

    private void OnOpenLogFolder(object sender, RoutedEventArgs e)
    {
        Directory.CreateDirectory(AuditLog.Directory);
        ShellOpen(AuditLog.Directory);
    }

    // =====================================================================
    // Shell helpers
    // =====================================================================
    private static void ShellOpen(string target)
    {
        try { Process.Start(new ProcessStartInfo(target) { UseShellExecute = true }); }
        catch (Exception ex) { MessageBox.Show(ex.Message, "Không mở được"); }
    }

    private static void RevealInExplorer(string path)
    {
        try { Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{path}\"") { UseShellExecute = true }); }
        catch { }
    }
}
