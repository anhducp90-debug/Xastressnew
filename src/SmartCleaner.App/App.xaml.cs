using System.Windows;
using System.Windows.Threading;
using SmartCleaner.Core.Cleanup;

namespace SmartCleaner.App;

public partial class App : Application
{
    private void OnUnhandledException(object sender, DispatcherUnhandledExceptionEventArgs e)
    {
        AuditLog.Write("LỖI KHÔNG MONG MUỐN: " + e.Exception);
        MessageBox.Show("Đã xảy ra lỗi:\n\n" + e.Exception.Message + "\n\nChi tiết đã được ghi vào nhật ký.",
            "SmartCleaner", MessageBoxButton.OK, MessageBoxImage.Error);
        e.Handled = true;
    }
}
