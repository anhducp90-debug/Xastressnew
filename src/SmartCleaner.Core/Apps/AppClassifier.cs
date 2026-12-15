using System.Text.RegularExpressions;

namespace SmartCleaner.Core.Apps;

/// <summary>
/// Classifies installed apps: System (do not uninstall) / Caution / Removable / Bloatware.
/// Priority: Windows flags (SystemComponent, NoRemove, Framework, NonRemovable…) > critical whitelist > bloatware > caution > removable.
/// </summary>
public static class AppClassifier
{
    private static Regex R(string pattern) => new(pattern, RegexOptions.IgnoreCase | RegexOptions.CultureInvariant | RegexOptions.Compiled);

    // ---- Do NOT uninstall: runtimes, frameworks, Windows components ----
    private static readonly (Regex Pattern, string Reason)[] SystemWin32 =
    {
        (R(@"^Microsoft Visual C\+\+ .*(Redistributable|Runtime)"), "Thư viện C++ dùng chung – nhiều phần mềm cần đến"),
        (R(@"^Microsoft \.NET|^\.NET (Runtime|Core)|Windows Desktop Runtime|ASP\.NET Core.*(Runtime|Hosting)|Microsoft ASP\.NET Core"), "Nền tảng .NET – nhiều phần mềm cần đến"),
        (R(@"^Microsoft Edge( WebView2 Runtime)?$|^Microsoft Edge Update"), "Trình duyệt/thành phần web của Windows (WebView2)"),
        (R(@"Microsoft Update Health Tools|Windows PC Health Check|Microsoft Windows Desktop Runtime|Update for Windows|Windows Driver Package"), "Thành phần cập nhật/hệ thống của Windows"),
        (R(@"DirectX|Universal CRT|Microsoft GameInput|Windows App Runtime|Microsoft Windows App Runtime"), "Thư viện hệ thống dùng chung"),
        (R(@"\bKB\d{6,8}\b"), "Bản cập nhật Windows"),
    };

    private static readonly (Regex Pattern, string Reason)[] SystemStore =
    {
        (R(@"^Microsoft\.(VCLibs|UI\.Xaml|NET\.Native|WindowsAppRuntime|Services\.Store\.Engagement|DirectX)"), "Thư viện nền cho ứng dụng Store"),
        (R(@"^Microsoft\.(WindowsStore|StorePurchaseApp|DesktopAppInstaller|SecHealthUI|Windows\.ShellExperienceHost|Windows\.StartMenuExperienceHost|AAD\.BrokerPlugin|AccountsControl|LockApp|Win32WebViewHost|Windows\.CloudExperienceHost|Windows\.SecHealthUI|WindowsAppRuntime|Windows\.Search|Windows\.ContentDeliveryManager|BioEnrollment|CredDialogHost|ECApp|Windows\.Apprep\.ChxApp|Windows\.AssignedAccessLockApp|Windows\.CallingShellApp|Windows\.OOBENetwork|Windows\.ParentalControls|Windows\.PeopleExperienceHost|Windows\.PinningConfirmationDialog|Windows\.XGpuEjectDialog|XboxGameCallableUI|Windows\.NarratorQuickStart|WindowsAppSDK|Edge|MicrosoftEdge|MicrosoftEdgeDevToolsClient)"), "Thành phần hệ thống của Windows"),
        (R(@"^(windows\.|Windows\.|MicrosoftWindows\.|InputApp|c5e2524a-ea46|E2A4F912-2574|1527c705-839a|F46D4000-FD22|NcsiUwpApp|Microsoft\.Windows\.)"), "Thành phần hệ thống của Windows"),
    };

    // ---- Junk apps / bloatware ----
    private static readonly (Regex Pattern, string Reason)[] BloatStore =
    {
        (R(@"^king\.com\.|CandyCrush|BubbleWitch|FarmHeroes"), "Game quảng cáo cài sẵn"),
        (R(@"^Microsoft\.(BingNews|BingWeather|BingFinance|BingSports|BingTravel|BingFoodAndDrink|BingHealthAndFitness|BingSearch)"), "Ứng dụng tin tức/thời tiết cài sẵn"),
        (R(@"^Microsoft\.(GetHelp|Getstarted|Microsoft3DViewer|Print3D|MSPaint3D|MicrosoftSolitaireCollection|MixedReality\.Portal|People|SkypeApp|WindowsFeedbackHub|WindowsMaps|ZuneVideo|MicrosoftOfficeHub|Office\.OneNote|Messaging|OneConnect|Wallet|549981C3F5F10|MicrosoftJournal|PowerAutomateDesktop|Windows\.DevHome)$"), "Ứng dụng Microsoft cài sẵn ít dùng"),
        (R(@"^MicrosoftTeams$|^MSTeams$"), "Teams bản cá nhân cài sẵn"),
        (R(@"^Clipchamp\.|Disney|TikTok|BytedancePte|Facebook|Instagram|Twitter|AmazonVideo|PrimeVideo|Netflix|SpotifyAB|LinkedIn|Hulu|Plex|Duolingo|PicsArt|Shazam|AdobePhotoshopExpress|ACGMediaPlayer|ActiproSoftware|CyberLink|Dolby(?!.*Audio)|Flipboard|HiddenCity|Keeper|McAfee|Norton|WildTangent|DragonManiaLegends|MarchofEmpires|Asphalt|Royal Revolt|Sling|XING|EclipseManager|PandoraMedia|Fitbit|Booking"), "Ứng dụng quảng cáo/dùng thử cài sẵn"),
    };

    private static readonly (Regex Pattern, string Reason)[] BloatWin32 =
    {
        (R(@"McAfee|Norton (Security|360|Online Backup)|LiveSafe|WebAdvisor"), "Phần mềm diệt virus dùng thử cài sẵn – trùng với Windows Defender"),
        (R(@"WildTangent|Booking\.com|Candy Crush|Dropbox (Promotion|Offer)|ExpressVPN.*Offer|Avast SafePrice|AVG (SafePrice|Secure Search)|Search ?Protect|Ask Toolbar|Conduit|Babylon|Hao123|Baidu|Yahoo.*Toolbar|Bing Bar|Toolbar$|Coupon|Shopping Assistant|Web Companion|OneLaunch|Wave Browser|Shift Browser|ByteFence|Reimage|Restoro|Fortect|PC Accelerate|PC Optimizer|Advanced SystemCare|Driver (Booster|Easy|Support|Updater)|DriverPack|Slimware|IObit|Segurazo|PC App Store|Web Bar|RAV Antivirus|RAV Endpoint|ReasonLabs|Opera.*Installer|Yandex|WinZip(?!.*Courier)|WinRAR.*Trial|Hola|Mobogenie|Wondershare Helper|Smart PC Cleaner|SpeedUpMyPC|MyPC Backup|Segment|Bonzi"), "Phần mềm rác/quảng cáo (PUP) thường bị cài kèm"),
        (R(@"Dell (SupportAssist Remediation|Digital Delivery|Customer Connect|Update for Windows Universal)|HP (Documentation|JumpStart|Sure Click|Wolf Security|Audio Switch|Connection Optimizer|Support Assistant|Registration)|Lenovo (Now|Welcome|App Explorer|Utility)|Acer (Jumpstart|Care Center|Collection|Portal|Quick Access)|ASUS (GiftBox|Live Update|Hello)|MyASUS|Samsung (Update|Recovery)|Toshiba (Service Station|Book Place)"), "Tiện ích quảng cáo/OEM cài sẵn"),
    };

    // ---- Caution ----
    private static readonly (Regex Pattern, string Reason)[] Caution =
    {
        (R(@"Driver|Chipset|Intel\(R\)|Intel® |Realtek|NVIDIA|AMD (Software|Chipset|Ryzen|Radeon)|Radeon|Synaptics|ELAN|Alps|Conexant|IDT |Qualcomm|Broadcom|Killer|Thunderbolt|Bluetooth|Wi-?Fi|Wireless|Touchpad|Fingerprint|Smart Card|Audio( |$)|Graphics|Management Engine|Rapid Storage|Optane|Serial IO|Dynamic Platform|Precise Touch"), "Driver/phần mềm phần cứng – gỡ có thể làm mất chức năng thiết bị"),
        (R(@"Kaspersky|ESET|Bitdefender|Avast|AVG|Sophos|Trend Micro|Malwarebytes|Panda|F-Secure|Webroot|Defender|BKAV|Comodo|G DATA|Avira|Windows Security"), "Phần mềm bảo mật – hãy chắc chắn vẫn còn chương trình diệt virus khác"),
        (R(@"Java\(TM\)|Java \d+|Python \d|Node\.js|Microsoft Visual Studio .*(Installer|Tools)|Windows Software Development Kit|Windows SDK|Git$|Microsoft ODBC|Microsoft OLE DB|SQL Server .*(Native Client|Shared|Browser|Writer|VSS)|Microsoft Access database engine|VC_redist|vs_|Windows Subsystem for Linux|WSL|Docker|VirtualBox|VMware (Player|Workstation|Tools)|Hyper-V|OpenSSL|Npcap|WinPcap|Bonjour|Apple Mobile Device Support|Apple Application Support|iCloud|Microsoft OneDrive|Microsoft 365|Office 16 Click-to-Run|Microsoft Office|Teams Machine-Wide|Lenovo Vantage|MyASUS|Dell (Command|Optimizer|Power Manager|Peripheral)|HP (Smart|Hotkey|System Event|Support Solutions Framework)|Logitech|Razer|Corsair|SteelSeries|Wacom|Epson|Canon|Brother|HP .*Printer|Printer|Scanner"), "Thành phần phát triển/dùng chung/thiết bị – có thể ứng dụng khác đang cần"),
    };

    private static readonly (Regex Pattern, string Reason)[] CautionStore =
    {
        (R(@"^Microsoft\.(HEIFImageExtension|HEVCVideoExtension|VP9VideoExtensions|WebMediaExtensions|WebpImageExtension|RawImageExtension|AV1VideoExtension|MPEG2VideoExtension|AVCEncoderVideoExtension|DolbyAudioExtensions)"), "Bộ giải mã ảnh/video – ứng dụng Ảnh/Phim cần đến"),
        (R(@"^Microsoft\.(Windows\.Photos|WindowsCalculator|WindowsNotepad|Paint|ScreenSketch|WindowsCamera|WindowsAlarms|WindowsSoundRecorder|WindowsTerminal|ZuneMusic|XboxIdentityProvider|Xbox\.TCUI|XboxGameOverlay|XboxGamingOverlay|XboxSpeechToTextOverlay|GamingApp|GamingServices|MicrosoftEdge\.Stable|Winget|WidgetsPlatformRuntime|StartExperiencesApp|OneDriveSync|ApplicationCompatibilityEnhancements|CrossDevice)"), "Ứng dụng tích hợp của Windows – nhiều người vẫn dùng"),
        (R(@"^(AppUp\.Intel|RealtekSemiconductor|NVIDIACorp|AdvancedMicroDevices|DellInc\.|Ad2C|SynapticsIncorporated|ELANMicroelectronics|DolbyLaboratories\.DolbyAudio|WavesAudio|B9ECED6F\.|E046963F\.|AD2F1837\.|DTSInc)"), "Bảng điều khiển driver phần cứng"),
    };

    public static void Classify(InstalledApp app)
    {
        (app.Category, app.Reason) = ClassifyCore(app);
    }

    private static (AppCategory, string) ClassifyCore(InstalledApp a)
    {
        if (a.Source == AppSource.Store)
        {
            var pkg = a.PackageName ?? a.Name;
            if (a.IsFramework) return (AppCategory.System, "Gói framework – ứng dụng khác phụ thuộc vào");
            if (a.NonRemovable) return (AppCategory.System, "Windows đánh dấu là không thể gỡ");
            if (string.Equals(a.SignatureKind, "System", StringComparison.OrdinalIgnoreCase)) return (AppCategory.System, "Gói hệ thống của Windows");
            foreach (var (p, r) in SystemStore) if (p.IsMatch(pkg)) return (AppCategory.System, r);
            foreach (var (p, r) in BloatStore) if (p.IsMatch(pkg) || p.IsMatch(a.Name)) return (AppCategory.Bloatware, r);
            foreach (var (p, r) in CautionStore) if (p.IsMatch(pkg)) return (AppCategory.Caution, r);
            return (AppCategory.Removable, "Ứng dụng Store bạn đã cài");
        }

        if (a.SystemComponent) return (AppCategory.System, "Thành phần hệ thống (ẩn khỏi Apps & features)");
        if (!string.IsNullOrEmpty(a.ParentKeyName) ||
            a.ReleaseType is { } rt && Regex.IsMatch(rt, "Update|Hotfix|Service Pack", RegexOptions.IgnoreCase))
            return (AppCategory.System, "Bản cập nhật của một phần mềm khác");
        if (a.NoRemove) return (AppCategory.System, "Nhà phát hành không cho phép gỡ");
        if (string.IsNullOrEmpty(a.UninstallString) && string.IsNullOrEmpty(a.QuietUninstallString) && a.ProductCode == null)
            return (AppCategory.System, "Không có trình gỡ cài đặt");
        foreach (var (p, r) in SystemWin32) if (p.IsMatch(a.Name)) return (AppCategory.System, r);
        foreach (var (p, r) in BloatWin32) if (p.IsMatch(a.Name) || p.IsMatch(a.Publisher)) return (AppCategory.Bloatware, r);
        foreach (var (p, r) in Caution) if (p.IsMatch(a.Name)) return (AppCategory.Caution, r);
        return (AppCategory.Removable, "Phần mềm bạn đã cài");
    }

    public static string ToVietnamese(this AppCategory c) => c switch
    {
        AppCategory.Bloatware => "Nên gỡ (app rác)",
        AppCategory.Removable => "Có thể gỡ",
        AppCategory.Caution => "Cân nhắc",
        _ => "Hệ thống – không gỡ",
    };
}
