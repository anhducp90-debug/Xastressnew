using System.Globalization;
using Microsoft.Win32;
using SmartCleaner.Core.Classification;
using SmartCleaner.Core.Cleanup;
using SmartCleaner.Core.Indexing;
using SmartCleaner.Core.Platform;

namespace SmartCleaner.Core.Fixes;

public sealed class FixStatus
{
    public long? ReclaimableBytes { get; init; }
    public string Summary { get; init; } = "";
    public bool Applicable { get; init; } = true;
}

public sealed class FixAction
{
    public required string Label { get; init; }
    public required string Description { get; init; }
    public RiskLevel Risk { get; init; }
    public bool RequiresAdmin { get; init; } = true;
    public string? Confirmation { get; init; }
    public required Func<FixContext, IProgress<string>, CancellationToken, Task> Run { get; init; }
}

public sealed class SystemFix
{
    public required string Id { get; init; }
    public required string Title { get; init; }
    public required string Explanation { get; init; }
    public required Func<FixContext, CancellationToken, Task<FixStatus>> Detect { get; init; }
    public List<FixAction> Actions { get; init; } = new();
}

public sealed class FixContext
{
    public required KnownFolders Folders { get; init; }
    public FileIndex? Index { get; init; }
    /// <summary>The drive chosen for quarantining/moving data (e.g. D:\).</summary>
    public string? TargetDrive { get; set; }
    public string SystemDrive => Folders.SystemDrive.Length > 0 ? Folders.SystemDrive : "C:";
    public string SystemRoot => SystemDrive.TrimEnd('\\') + "\\";
}

/// <summary>
/// Hidden space hogs on drive C: that Disk Cleanup and ordinary cleaners do not handle (or handle poorly).
/// Every action uses official Windows tools (powercfg, DISM, vssadmin, cleanmgr, diskpart, compact).
/// </summary>
public static class SystemFixes
{
    private const long GB = 1024L * 1024 * 1024;

    public static List<SystemFix> Build() => new()
    {
        Hibernation(),
        ShadowCopies(),
        ComponentStore(),
        AdvancedDiskCleanup(),
        ReservedStorage(),
        InstallerOrphansFix(),
        SearchIndex(),
        VirtualDisks(),
        CompactOs(),
        RecycleBinFix(),
        PageFile(),
    };

    private static long FileSize(string path)
    {
        try { var f = new FileInfo(path); return f.Exists ? f.Length : 0; } catch { return 0; }
    }

    private static long IndexedSize(FixContext ctx, string path)
    {
        if (ctx.Index == null) return 0;
        var i = ctx.Index.FindByPath(path);
        return i >= 0 ? ctx.Index.Size(i) : 0;
    }

    private static Task RunTool(string exe, string args, IProgress<string> log, CancellationToken ct, bool requireZero = true)
        => RunToolCore(exe, args, log, ct, requireZero);

    private static async Task RunToolCore(string exe, string args, IProgress<string> log, CancellationToken ct, bool requireZero)
    {
        var r = await ProcessRunner.RunAsync(ProcessRunner.SystemTool(exe), args, log, ct);
        AuditLog.Write($"LỆNH  {exe} {args}  => {r.ExitCode}");
        if (requireZero && r.ExitCode != 0) throw new InvalidOperationException($"{exe} trả về mã lỗi {r.ExitCode}.");
    }

    // 1. Hibernation file
    private static SystemFix Hibernation() => new()
    {
        Id = "hiberfil",
        Title = "Tệp ngủ đông (hiberfil.sys)",
        Explanation = "hiberfil.sys thường bằng 40–75% dung lượng RAM (máy 32 GB RAM có thể mất 12–24 GB). " +
                      "Chế độ 'reduced' chỉ giữ cho Fast Startup (~20% RAM). Tắt hẳn sẽ mất chế độ Ngủ đông và Fast Startup.",
        Detect = (ctx, _) =>
        {
            var size = FileSize(Path.Combine(ctx.SystemRoot, "hiberfil.sys"));
            return Task.FromResult(new FixStatus
            {
                ReclaimableBytes = size,
                Applicable = size > 0,
                Summary = size > 0 ? $"hiberfil.sys đang chiếm {Format.Bytes(size)}" : "Ngủ đông đã tắt",
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Thu nhỏ (giữ Fast Startup)", Risk = RiskLevel.Low,
                Description = "powercfg /h /type reduced",
                Run = (_, log, ct) => RunTool("powercfg.exe", "/h /type reduced", log, ct),
            },
            new FixAction
            {
                Label = "Tắt ngủ đông", Risk = RiskLevel.Medium,
                Description = "powercfg /h off – giải phóng toàn bộ hiberfil.sys",
                Confirmation = "Tắt Ngủ đông và Fast Startup? (Có thể bật lại bằng 'powercfg /h on')",
                Run = (_, log, ct) => RunTool("powercfg.exe", "/h off", log, ct),
            },
            new FixAction
            {
                Label = "Bật lại", Risk = RiskLevel.Low, Description = "powercfg /h on",
                Run = (_, log, ct) => RunTool("powercfg.exe", "/h on", log, ct),
            },
        },
    };

    // 2. Shadow copies / System Restore
    private static SystemFix ShadowCopies() => new()
    {
        Id = "shadow",
        Title = "Điểm khôi phục hệ thống (Shadow Copies)",
        Explanation = "Nằm trong 'System Volume Information' – Explorer và hầu hết app dọn rác KHÔNG nhìn thấy. " +
                      "Có thể chiếm 10–30% ổ C:. Giới hạn dung lượng sẽ để Windows tự xoá bản cũ.",
        Detect = async (ctx, ct) =>
        {
            var s = await ProcessRunner.PowerShellAsync(
                "(Get-CimInstance Win32_ShadowStorage | Measure-Object -Property UsedSpace -Sum).Sum", ct);
            if (long.TryParse(s, NumberStyles.Integer, CultureInfo.InvariantCulture, out var used))
                return new FixStatus { ReclaimableBytes = used, Applicable = used > 0, Summary = $"Shadow copies đang dùng {Format.Bytes(used)}" };
            return new FixStatus
            {
                Summary = Elevation.IsAdministrator ? "Không có hoặc không đọc được" : "Cần quyền Admin để đo",
                Applicable = true,
            };
        },
        Actions =
        {
            new FixAction
            {
                Label = "Giới hạn 5% ổ C:", Risk = RiskLevel.Low,
                Description = "vssadmin resize shadowstorage /maxsize=5% – Windows tự xoá điểm khôi phục cũ vượt hạn mức",
                Run = (ctx, log, ct) => RunTool("vssadmin.exe", $"resize shadowstorage /for={ctx.SystemDrive} /on={ctx.SystemDrive} /maxsize=5%", log, ct),
            },
            new FixAction
            {
                Label = "Xoá bản cũ nhất", Risk = RiskLevel.Medium,
                Description = "vssadmin delete shadows /oldest",
                Run = (ctx, log, ct) => RunTool("vssadmin.exe", $"delete shadows /for={ctx.SystemDrive} /oldest /quiet", log, ct),
            },
            new FixAction
            {
                Label = "Xoá tất cả", Risk = RiskLevel.High,
                Description = "vssadmin delete shadows /all – mất mọi điểm khôi phục",
                Confirmation = "Xoá TẤT CẢ điểm khôi phục hệ thống trên ổ C:? Bạn sẽ không thể dùng System Restore để quay lại thời điểm trước.",
                Run = (ctx, log, ct) => RunTool("vssadmin.exe", $"delete shadows /for={ctx.SystemDrive} /all /quiet", log, ct),
            },
        },
    };

    // 3. WinSxS
    private static SystemFix ComponentStore() => new()
    {
        Id = "winsxs",
        Title = "Kho thành phần Windows (WinSxS)",
        Explanation = "KHÔNG được xoá tay. DISM dọn các phiên bản thành phần cũ đã bị thay thế bởi bản cập nhật. " +
                      "Lưu ý: kích thước WinSxS hiển thị trong Explorer bị thổi phồng do hard link.",
        Detect = (ctx, _) =>
        {
            var size = IndexedSize(ctx, Path.Combine(ctx.Folders.WindowsDir, "WinSxS"));
            return Task.FromResult(new FixStatus
            {
                Summary = size > 0 ? $"WinSxS (tính cả hard link): {Format.Bytes(size)} – thường dọn được 1–8 GB" : "Chạy 'Phân tích' để xem chi tiết",
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Phân tích", Risk = RiskLevel.Low, Description = "DISM /AnalyzeComponentStore (chỉ đọc)",
                Run = (_, log, ct) => RunTool("dism.exe", "/Online /Cleanup-Image /AnalyzeComponentStore", log, ct, false),
            },
            new FixAction
            {
                Label = "Dọn dẹp", Risk = RiskLevel.Low, Description = "DISM /StartComponentCleanup (5–30 phút)",
                Run = (_, log, ct) => RunTool("dism.exe", "/Online /Cleanup-Image /StartComponentCleanup", log, ct),
            },
            new FixAction
            {
                Label = "Dọn sâu (ResetBase)", Risk = RiskLevel.Medium,
                Description = "DISM /StartComponentCleanup /ResetBase – sau đó không gỡ được các bản cập nhật đã cài",
                Confirmation = "ResetBase sẽ khiến bạn KHÔNG thể gỡ bỏ các bản cập nhật Windows đã cài. Tiếp tục?",
                Run = (_, log, ct) => RunTool("dism.exe", "/Online /Cleanup-Image /StartComponentCleanup /ResetBase", log, ct),
            },
        },
    };

    // 4. Disk Cleanup with every handler enabled (incl. Windows Update Cleanup, Previous Installations)
    private const int SageSetId = 4711;

    private static SystemFix AdvancedDiskCleanup() => new()
    {
        Id = "cleanmgr",
        Title = "Windows Disk Cleanup nâng cao (toàn bộ mục hệ thống)",
        Explanation = "Bật TẤT CẢ trình dọn của Windows (Windows Update Cleanup, Previous Windows installation(s) / Windows.old, " +
                      "Delivery Optimization, Device driver packages, Windows upgrade log files…) rồi chạy tự động. " +
                      "Đây là cách an toàn nhất để xoá Windows.old và $Windows.~BT (thường không xoá tay được do quyền TrustedInstaller).",
        Detect = (ctx, _) =>
        {
            long size = 0;
            foreach (var p in new[] { "Windows.old", "$Windows.~BT", "$Windows.~WS" })
                size += IndexedSize(ctx, Path.Combine(ctx.SystemRoot, p));
            return Task.FromResult(new FixStatus
            {
                ReclaimableBytes = size > 0 ? size : null,
                Summary = size > 0 ? $"Windows.old/$Windows.~BT: {Format.Bytes(size)} + bộ đệm cập nhật" : "Dọn bộ đệm Windows Update, gói driver cũ, log nâng cấp…",
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Chạy dọn tự động", Risk = RiskLevel.Medium,
                Description = "Bật tất cả handler trong VolumeCaches rồi chạy cleanmgr /sagerun",
                Confirmation = "Chạy Windows Disk Cleanup với TẤT CẢ các mục (bao gồm Windows.old – sẽ không thể quay lại bản Windows trước). Tiếp tục?",
                Run = async (ctx, log, ct) =>
                {
                    if (!OperatingSystem.IsWindows()) throw new PlatformNotSupportedException();
                    using (var caches = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\Explorer\VolumeCaches", true)
                                        ?? throw new UnauthorizedAccessException("Cần quyền Admin"))
                    {
                        foreach (var name in caches.GetSubKeyNames())
                        {
                            // Do not empty the Downloads folder / Recycle Bin / user files implicitly.
                            if (name.Contains("Downloads", StringComparison.OrdinalIgnoreCase)) continue;
                            if (name.Contains("Recycle Bin", StringComparison.OrdinalIgnoreCase)) continue;
                            using var k = caches.OpenSubKey(name, true);
                            k?.SetValue($"StateFlags{SageSetId:0000}", 2, RegistryValueKind.DWord);
                            log.Report($"  bật: {name}");
                        }
                    }
                    await RunTool("cleanmgr.exe", $"/sagerun:{SageSetId}", log, ct, false);
                },
            },
            new FixAction
            {
                Label = "Mở Disk Cleanup", Risk = RiskLevel.Low, RequiresAdmin = false,
                Description = "Mở giao diện Disk Cleanup để chọn thủ công",
                Run = (ctx, log, ct) => RunTool("cleanmgr.exe", $"/d {ctx.SystemDrive}", log, ct, false),
            },
        },
    };

    // 5. Reserved storage
    private static SystemFix ReservedStorage() => new()
    {
        Id = "reserved",
        Title = "Bộ nhớ dự trữ (Reserved Storage)",
        Explanation = "Windows 10/11 giữ ~7 GB cho cập nhật. Tắt đi sẽ trả lại dung lượng này; cập nhật vẫn chạy nhưng có thể thất bại khi ổ quá đầy.",
        Detect = async (_, ct) =>
        {
            var s = await ProcessRunner.PowerShellAsync("(Get-WindowsReservedStorageState).ReservedStorageState", ct);
            var on = s?.Contains("Enabled", StringComparison.OrdinalIgnoreCase) == true;
            return new FixStatus
            {
                ReclaimableBytes = on ? 7 * GB : null,
                Applicable = on || s == null,
                Summary = s == null ? "Không xác định (cần Admin, Windows 10 2004+)" : on ? "Đang BẬT (~7 GB)" : "Đã tắt",
            };
        },
        Actions =
        {
            new FixAction
            {
                Label = "Tắt", Risk = RiskLevel.Medium, Description = "DISM /Set-ReservedStorageState /State:Disabled",
                Run = (_, log, ct) => RunTool("dism.exe", "/Online /Set-ReservedStorageState /State:Disabled", log, ct),
            },
            new FixAction
            {
                Label = "Bật lại", Risk = RiskLevel.Low, Description = "DISM /Set-ReservedStorageState /State:Enabled",
                Run = (_, log, ct) => RunTool("dism.exe", "/Online /Set-ReservedStorageState /State:Enabled", log, ct),
            },
        },
    };

    // 6. Orphaned Windows Installer packages
    private static SystemFix InstallerOrphansFix() => new()
    {
        Id = "msi-orphans",
        Title = "Gói cài đặt mồ côi trong Windows\\Installer",
        Explanation = "Thư mục C:\\Windows\\Installer giữ .msi/.msp của mọi phần mềm/bản vá – các tệp không còn được phần mềm nào tham chiếu " +
                      "có thể lên tới hàng chục GB. Ứng dụng đối chiếu bằng 2 nguồn (MSI API + Registry) và CHỈ CÁCH LY sang ổ khác (khôi phục được).",
        Detect = (ctx, _) =>
        {
            var r = InstallerOrphans.Find(ctx.Folders.WindowsDir);
            var size = r.Orphans.Sum(o => o.Length);
            return Task.FromResult(new FixStatus
            {
                ReclaimableBytes = size,
                Applicable = r.Orphans.Count > 0,
                Summary = r.Error ?? $"{r.Orphans.Count} tệp mồ côi – {Format.Bytes(size)} (đang được dùng: {r.ReferencedCount} gói)",
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Cách ly sang ổ khác", Risk = RiskLevel.Medium,
                Description = "Di chuyển các tệp mồ côi sang <ổ đích>\\SmartCleaner.Quarantine (khôi phục được ở tab Nhật ký)",
                Run = async (ctx, log, ct) =>
                {
                    if (string.IsNullOrEmpty(ctx.TargetDrive)) throw new InvalidOperationException("Hãy chọn ổ đĩa đích (khác ổ C:).");
                    var r = InstallerOrphans.Find(ctx.Folders.WindowsDir);
                    if (r.Error != null) throw new InvalidOperationException(r.Error);
                    var items = r.Orphans.Select(o => new CleanupItem { Path = o.FullName, ExpectedSize = o.Length }).ToList();
                    var res = await Task.Run(() => QuarantineRaw(items, ctx.TargetDrive!, log, ct), ct);
                    log.Report($"Đã cách ly {res.ok} tệp, {Format.Bytes(res.bytes)}; lỗi {res.fail}.");
                },
            },
        },
    };

    /// <summary>Quarantines system files (outside the usual guard, because the fix logic has already verified them).</summary>
    private static (int ok, int fail, long bytes) QuarantineRaw(List<CleanupItem> items, string targetDrive, IProgress<string> log, CancellationToken ct)
    {
        var session = Path.Combine(targetDrive, "SmartCleaner.Quarantine", DateTime.Now.ToString("yyyyMMdd-HHmmss"));
        Directory.CreateDirectory(session);
        var manifest = new List<QuarantineEntry>();
        int ok = 0, fail = 0;
        long bytes = 0;
        foreach (var it in items)
        {
            ct.ThrowIfCancellationRequested();
            try
            {
                var root = Path.GetPathRoot(it.Path)!;
                var dest = Path.Combine(session, root.TrimEnd('\\', ':'), it.Path[root.Length..]);
                Directory.CreateDirectory(Path.GetDirectoryName(dest)!);
                File.Move(it.Path, dest);
                manifest.Add(new QuarantineEntry { Original = it.Path, Stored = dest, Size = it.ExpectedSize });
                ok++;
                bytes += it.ExpectedSize;
                AuditLog.Write($"CÁCH LY  {it.Path} -> {dest}");
                if (ok % 20 == 0) log.Report($"  {ok}/{items.Count}...");
            }
            catch (Exception ex)
            {
                fail++;
                log.Report($"  lỗi {it.Path}: {ex.Message}");
            }
        }
        File.WriteAllText(Path.Combine(session, "manifest.json"), System.Text.Json.JsonSerializer.Serialize(manifest));
        return (ok, fail, bytes);
    }

    // 7. Windows Search index
    private static string SearchDataDir(FixContext ctx) =>
        Path.Combine(ctx.Folders.ProgramData, "Microsoft", "Search", "Data", "Applications", "Windows");

    private static SystemFix SearchIndex() => new()
    {
        Id = "search-index",
        Title = "Cơ sở dữ liệu Windows Search bị phình",
        Explanation = "Windows.edb/Windows.db đôi khi phình tới 10–100 GB do lỗi. Xây dựng lại chỉ mục sẽ thu nhỏ về kích thước bình thường " +
                      "(tìm kiếm trong Start/Explorer có thể chậm vài giờ trong lúc lập chỉ mục lại).",
        Detect = (ctx, _) =>
        {
            var dir = SearchDataDir(ctx);
            long size = IndexedSize(ctx, dir);
            if (size == 0)
            {
                try { size = new DirectoryInfo(dir).EnumerateFiles("*", SearchOption.AllDirectories).Sum(f => f.Length); } catch { }
            }
            return Task.FromResult(new FixStatus
            {
                ReclaimableBytes = size > 2 * GB ? size : null,
                Applicable = size > 2 * GB,
                Summary = size > 0 ? $"Chỉ mục tìm kiếm: {Format.Bytes(size)}" + (size > 2 * GB ? " – bất thường, nên xây lại" : " – bình thường")
                                   : "Không đo được (cần Admin)",
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Xây dựng lại chỉ mục", Risk = RiskLevel.Medium,
                Description = "Dừng dịch vụ WSearch, xoá cơ sở dữ liệu, khởi động lại",
                Confirmation = "Dừng Windows Search, xoá cơ sở dữ liệu chỉ mục và xây dựng lại từ đầu?",
                Run = async (ctx, log, ct) =>
                {
                    await RunTool("sc.exe", "stop WSearch", log, ct, false);
                    await Task.Delay(3000, ct);
                    var dir = SearchDataDir(ctx);
                    foreach (var f in Directory.EnumerateFileSystemEntries(dir))
                    {
                        try
                        {
                            if (Directory.Exists(f)) CleanupExecutor.DeleteDirectoryNoFollow(f); else File.Delete(f);
                            log.Report("  đã xoá " + f);
                        }
                        catch (Exception ex) { log.Report($"  lỗi {f}: {ex.Message}"); }
                    }
                    AuditLog.Write("XÂY LẠI CHỈ MỤC TÌM KIẾM " + dir);
                    await RunTool("sc.exe", "start WSearch", log, ct, false);
                },
            },
        },
    };

    // 8. WSL / Docker / Hyper-V virtual disks
    private static List<int> FindVirtualDisks(FixContext ctx)
    {
        var list = new List<int>();
        var idx = ctx.Index;
        if (idx == null) return list;
        for (var i = 0; i < idx.Count; i++)
        {
            if (idx.IsDirectory(i) || idx.Size(i) < GB) continue;
            var n = idx.NameSpan(i);
            if (n.EndsWith(".vhdx", StringComparison.OrdinalIgnoreCase) || n.EndsWith(".vhd", StringComparison.OrdinalIgnoreCase))
                list.Add(i);
        }
        return list.OrderByDescending(idx.Size).ToList();
    }

    private static SystemFix VirtualDisks() => new()
    {
        Id = "vhdx",
        Title = "Ổ đĩa ảo WSL / Docker / Hyper-V (.vhdx)",
        Explanation = "Ổ ảo động chỉ phình to mà KHÔNG tự co lại khi bạn xoá dữ liệu bên trong (ext4.vhdx của WSL, docker_data.vhdx…). " +
                      "Nén (compact) sẽ trả lại phần trống. Mẹo: chạy 'sudo fstrim -av' trong WSL trước để nén hiệu quả hơn.",
        Detect = (ctx, _) =>
        {
            var disks = FindVirtualDisks(ctx);
            var total = disks.Sum(d => ctx.Index!.Size(d));
            return Task.FromResult(new FixStatus
            {
                Applicable = disks.Count > 0,
                Summary = ctx.Index == null ? "Hãy quét ổ C: trước"
                    : disks.Count == 0 ? "Không có ổ ảo > 1 GB"
                    : $"{disks.Count} ổ ảo, tổng {Format.Bytes(total)}: " + string.Join(", ", disks.Take(3).Select(d => $"{ctx.Index!.Name(d)} ({Format.Bytes(ctx.Index.Size(d))})")),
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Nén tất cả (compact)", Risk = RiskLevel.Medium,
                Description = "wsl --shutdown, dừng Docker, rồi diskpart: attach readonly → compact vdisk → detach",
                Confirmation = "Thao tác sẽ tắt WSL và cần đóng Docker Desktop/máy ảo Hyper-V. Tiếp tục?",
                Run = async (ctx, log, ct) =>
                {
                    var disks = FindVirtualDisks(ctx);
                    if (disks.Count == 0) { log.Report("Không có ổ ảo nào."); return; }
                    await RunTool("wsl.exe", "--shutdown", log, ct, false);
                    foreach (var d in disks)
                    {
                        var path = ctx.Index!.FullPath(d);
                        var before = FileSize(path);
                        var script = $"select vdisk file=\"{path}\"\r\nattach vdisk readonly\r\ncompact vdisk\r\ndetach vdisk\r\nexit\r\n";
                        var tmp = Path.Combine(Path.GetTempPath(), $"smartcleaner-diskpart-{Guid.NewGuid():N}.txt");
                        await File.WriteAllTextAsync(tmp, script, ct);
                        try { await RunTool("diskpart.exe", $"/s \"{tmp}\"", log, ct, false); }
                        finally { try { File.Delete(tmp); } catch { } }
                        var after = FileSize(path);
                        log.Report($"{Path.GetFileName(path)}: {Format.Bytes(before)} → {Format.Bytes(after)} (giảm {Format.Bytes(before - after)})");
                    }
                },
            },
        },
    };

    // 9. CompactOS
    private static SystemFix CompactOs() => new()
    {
        Id = "compactos",
        Title = "Nén hệ điều hành (CompactOS)",
        Explanation = "Nén các tệp Windows một cách trong suốt (tính năng chính thức của Microsoft). Tiết kiệm 2–5 GB, " +
                      "ảnh hưởng hiệu năng không đáng kể trên CPU hiện đại. Có thể đảo ngược.",
        Detect = (_, _) => Task.FromResult(new FixStatus { ReclaimableBytes = null, Summary = "Ước tính tiết kiệm 2–5 GB" }),
        Actions =
        {
            new FixAction
            {
                Label = "Kiểm tra trạng thái", Risk = RiskLevel.Low, Description = "compact /CompactOS:query",
                Run = (_, log, ct) => RunTool("compact.exe", "/CompactOS:query", log, ct, false),
            },
            new FixAction
            {
                Label = "Bật nén", Risk = RiskLevel.Low, Description = "compact /CompactOS:always (10–20 phút)",
                Run = (_, log, ct) => RunTool("compact.exe", "/CompactOS:always", log, ct, false),
            },
            new FixAction
            {
                Label = "Tắt nén", Risk = RiskLevel.Low, Description = "compact /CompactOS:never",
                Run = (_, log, ct) => RunTool("compact.exe", "/CompactOS:never", log, ct, false),
            },
        },
    };

    // 10. Recycle Bin
    private static SystemFix RecycleBinFix() => new()
    {
        Id = "recycle",
        Title = "Thùng rác",
        Explanation = "Tệp trong Thùng rác VẪN chiếm dung lượng ổ đĩa. Làm trống để thực sự giải phóng.",
        Detect = (ctx, _) =>
        {
            var (bytes, items) = NativeMethods.QueryRecycleBin(ctx.SystemRoot);
            return Task.FromResult(new FixStatus
            {
                ReclaimableBytes = bytes,
                Applicable = bytes > 0,
                Summary = $"{items} mục – {Format.Bytes(bytes)}",
            });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Làm trống", Risk = RiskLevel.Medium, RequiresAdmin = false,
                Description = "Xoá vĩnh viễn mọi thứ trong Thùng rác của ổ C:",
                Confirmation = "Làm trống Thùng rác của ổ C:? Không thể khôi phục sau khi làm trống.",
                Run = (ctx, log, _) =>
                {
                    var ok = NativeMethods.EmptyRecycleBin(ctx.SystemRoot);
                    AuditLog.Write("LÀM TRỐNG THÙNG RÁC " + ctx.SystemRoot);
                    log.Report(ok ? "Đã làm trống Thùng rác." : "Không làm trống được Thùng rác.");
                    return Task.CompletedTask;
                },
            },
        },
    };

    // 11. Pagefile
    private static SystemFix PageFile() => new()
    {
        Id = "pagefile",
        Title = "Tệp hoán đổi (pagefile.sys)",
        Explanation = "Có thể lớn bằng RAM hoặc hơn. Nếu có ổ khác, có thể chuyển pagefile sang ổ đó hoặc đặt kích thước cố định. " +
                      "Không nên tắt hẳn pagefile.",
        Detect = (ctx, _) =>
        {
            var size = FileSize(Path.Combine(ctx.SystemRoot, "pagefile.sys")) + FileSize(Path.Combine(ctx.SystemRoot, "swapfile.sys"));
            return Task.FromResult(new FixStatus { Summary = $"pagefile.sys + swapfile.sys: {Format.Bytes(size)}", Applicable = size > 0 });
        },
        Actions =
        {
            new FixAction
            {
                Label = "Mở cài đặt bộ nhớ ảo", Risk = RiskLevel.Low, RequiresAdmin = false,
                Description = "Mở System Properties → Performance → Advanced → Virtual memory",
                Run = (_, log, ct) => RunTool("SystemPropertiesPerformance.exe", "", log, ct, false),
            },
        },
    };

    /// <summary>Space used on drive C: that the scan cannot account for (shadow copies, inaccessible folders, NTFS metadata...).</summary>
    public static (long Used, long Scanned, long Unexplained) UnexplainedSpace(FileIndex index, string systemRoot)
    {
        var (total, free) = NativeMethods.GetDiskSpace(systemRoot);
        var used = total - free;
        long scanned = 0;
        foreach (var r in index.Roots)
            if (string.Equals(index.Name(r).TrimEnd('\\'), systemRoot.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase))
                scanned = index.Size(r);
        return (used, scanned, used - scanned);
    }
}
