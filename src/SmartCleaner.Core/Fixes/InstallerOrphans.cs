using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32;

namespace SmartCleaner.Core.Fixes;

/// <summary>
/// Finds orphaned .msi/.msp files in C:\Windows\Installer (no longer referenced by any installed product/patch).
/// For safety a file is KEPT if EITHER of 2 independent sources (the MSI API and the registry) references it.
/// Orphans are only MOVED to quarantine on another drive (restorable), never deleted outright.
/// </summary>
public static class InstallerOrphans
{
    public sealed record Result(List<FileInfo> Orphans, int ReferencedCount, string? Error);

    public static Result Find(string windowsDir)
    {
        if (!OperatingSystem.IsWindows()) return new Result(new(), 0, "Chỉ hỗ trợ Windows");
        var installerDir = Path.Combine(windowsDir, "Installer");
        if (!Directory.Exists(installerDir)) return new Result(new(), 0, "Không tìm thấy thư mục Windows\\Installer");

        var referenced = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var apiCount = 0;
        try { apiCount = CollectFromMsiApi(referenced); } catch { }
        var regCount = 0;
        try { regCount = CollectFromRegistry(referenced); } catch { }

        // If both sources found nothing, something is wrong (permissions/API error) => do not report any orphans.
        if (referenced.Count == 0 || (apiCount == 0 && regCount == 0))
            return new Result(new(), 0, "Không đọc được danh sách gói đã cài – dừng lại để an toàn (hãy chạy với quyền Admin).");

        var orphans = new List<FileInfo>();
        try
        {
            foreach (var f in new DirectoryInfo(installerDir).EnumerateFiles("*", SearchOption.TopDirectoryOnly))
            {
                var ext = f.Extension.ToLowerInvariant();
                if (ext != ".msi" && ext != ".msp") continue;
                if (!referenced.Contains(f.FullName)) orphans.Add(f);
            }
        }
        catch (Exception ex)
        {
            return new Result(new(), referenced.Count, "Không đọc được Windows\\Installer: " + ex.Message);
        }
        return new Result(orphans.OrderByDescending(o => o.Length).ToList(), referenced.Count, null);
    }

    private static int CollectFromRegistry(HashSet<string> referenced)
    {
        if (!OperatingSystem.IsWindows()) return 0;
        var n = 0;
        using var userData = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\Installer\UserData");
        if (userData == null) return 0;
        foreach (var sid in userData.GetSubKeyNames())
        {
            using var products = userData.OpenSubKey($@"{sid}\Products");
            if (products != null)
            {
                foreach (var p in products.GetSubKeyNames())
                {
                    using var ip = products.OpenSubKey($@"{p}\InstallProperties");
                    if (ip?.GetValue("LocalPackage") is string lp && lp.Length > 0) { referenced.Add(lp); n++; }
                }
            }
            using var patches = userData.OpenSubKey($@"{sid}\Patches");
            if (patches != null)
            {
                foreach (var p in patches.GetSubKeyNames())
                {
                    using var pk = patches.OpenSubKey(p);
                    if (pk?.GetValue("LocalPackage") is string lp && lp.Length > 0) { referenced.Add(lp); n++; }
                }
            }
        }
        return n;
    }

    // ---------- MSI API ----------
    private const int MSIINSTALLCONTEXT_ALL = 7;
    private const int MSIINSTALLCONTEXT_MACHINE = 4;
    private const int MSIPATCHSTATE_ALL = 15;
    private const int ERROR_SUCCESS = 0, ERROR_NO_MORE_ITEMS = 259, ERROR_MORE_DATA = 234;

    [DllImport("msi.dll", CharSet = CharSet.Unicode)]
    private static extern int MsiEnumProductsExW(string? szProductCode, string? szUserSid, int dwContext, int dwIndex,
        StringBuilder szInstalledProductCode, out int pdwInstalledContext, StringBuilder? szSid, ref int pcchSid);

    [DllImport("msi.dll", CharSet = CharSet.Unicode)]
    private static extern int MsiGetProductInfoExW(string szProductCode, string? szUserSid, int dwContext, string szProperty,
        StringBuilder? szValue, ref int pcchValue);

    [DllImport("msi.dll", CharSet = CharSet.Unicode)]
    private static extern int MsiEnumPatchesExW(string? szProductCode, string? szUserSid, int dwContext, int dwFilter, int dwIndex,
        StringBuilder szPatchCode, StringBuilder szTargetProductCode, out int pdwTargetProductContext, StringBuilder? szTargetUserSid,
        ref int pcchTargetUserSid);

    [DllImport("msi.dll", CharSet = CharSet.Unicode)]
    private static extern int MsiGetPatchInfoExW(string szPatchCode, string szProductCode, string? szUserSid, int dwContext,
        string szProperty, StringBuilder? lpValue, ref int pcchValue);

    private static int CollectFromMsiApi(HashSet<string> referenced)
    {
        var n = 0;
        for (var i = 0; ; i++)
        {
            var code = new StringBuilder(39);
            var sid = new StringBuilder(256);
            var sidLen = sid.Capacity;
            var r = MsiEnumProductsExW(null, "s-1-1-0", MSIINSTALLCONTEXT_ALL, i, code, out var ctx, sid, ref sidLen);
            if (r == ERROR_NO_MORE_ITEMS) break;
            if (r != ERROR_SUCCESS) break;
            var userSid = ctx == MSIINSTALLCONTEXT_MACHINE ? null : sid.ToString();
            var lp = GetProductProp(code.ToString(), userSid, ctx, "LocalPackage");
            if (!string.IsNullOrEmpty(lp)) { referenced.Add(lp); n++; }
        }

        for (var i = 0; ; i++)
        {
            var patch = new StringBuilder(39);
            var product = new StringBuilder(39);
            var sid = new StringBuilder(256);
            var sidLen = sid.Capacity;
            var r = MsiEnumPatchesExW(null, "s-1-1-0", MSIINSTALLCONTEXT_ALL, MSIPATCHSTATE_ALL, i, patch, product, out var ctx, sid, ref sidLen);
            if (r == ERROR_NO_MORE_ITEMS) break;
            if (r != ERROR_SUCCESS) break;
            var userSid = ctx == MSIINSTALLCONTEXT_MACHINE ? null : sid.ToString();
            var len = 0;
            var rr = MsiGetPatchInfoExW(patch.ToString(), product.ToString(), userSid, ctx, "LocalPackage", null, ref len);
            if (rr != ERROR_SUCCESS && rr != ERROR_MORE_DATA) continue;
            var sb = new StringBuilder(len + 1);
            len = sb.Capacity;
            if (MsiGetPatchInfoExW(patch.ToString(), product.ToString(), userSid, ctx, "LocalPackage", sb, ref len) == ERROR_SUCCESS
                && sb.Length > 0)
            {
                referenced.Add(sb.ToString());
                n++;
            }
        }
        return n;
    }

    private static string? GetProductProp(string code, string? sid, int ctx, string prop)
    {
        var len = 0;
        var r = MsiGetProductInfoExW(code, sid, ctx, prop, null, ref len);
        if (r != ERROR_SUCCESS && r != ERROR_MORE_DATA) return null;
        var sb = new StringBuilder(len + 1);
        len = sb.Capacity;
        return MsiGetProductInfoExW(code, sid, ctx, prop, sb, ref len) == ERROR_SUCCESS ? sb.ToString() : null;
    }
}
