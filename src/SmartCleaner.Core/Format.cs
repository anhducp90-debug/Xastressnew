using System.Globalization;

namespace SmartCleaner.Core;

public static class Format
{
    private static readonly string[] Units = { "B", "KB", "MB", "GB", "TB" };

    public static string Bytes(long bytes)
    {
        if (bytes < 0) return "-" + Bytes(-bytes);
        double v = bytes;
        var u = 0;
        while (v >= 1024 && u < Units.Length - 1)
        {
            v /= 1024;
            u++;
        }
        return u == 0 ? $"{bytes} B" : v.ToString(v >= 100 ? "0" : v >= 10 ? "0.0" : "0.00", CultureInfo.GetCultureInfo("vi-VN")) + " " + Units[u];
    }

    public static string Age(long utcTicks, DateTime nowUtc)
    {
        if (utcTicks <= 0) return "Không rõ";
        var days = (nowUtc.Ticks - utcTicks) / (double)TimeSpan.TicksPerDay;
        if (days < 1) return "Hôm nay";
        if (days < 2) return "Hôm qua";
        if (days < 31) return $"{(int)days} ngày trước";
        if (days < 365) return $"{(int)(days / 30.4)} tháng trước";
        var years = days / 365.25;
        return years < 2 ? $"{(int)(days / 30.4)} tháng trước" : $"{years:0.#} năm trước";
    }
}
