# UI smoke test on a real Windows machine (CI): launch the exe, click "Scan", capture screenshots of every tab.
param([string]$Exe = "dist\SmartCleaner.exe", [string]$OutDir = "ui-shots", [int]$ScanSeconds = 150)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes, System.Windows.Forms, System.Drawing
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Shot([string]$name) {
    $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $bmp = New-Object System.Drawing.Bitmap $b.Width, $b.Height
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.CopyFromScreen($b.Location, [System.Drawing.Point]::Empty, $b.Size)
    $bmp.Save((Join-Path $OutDir "$name.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $bmp.Dispose()
    Write-Host "screenshot: $name"
}

$p = Start-Process -FilePath $Exe -PassThru
$root = [System.Windows.Automation.AutomationElement]::RootElement
$win = $null
for ($i = 0; $i -lt 60 -and -not $win; $i++) {
    Start-Sleep -Seconds 1
    if ($p.HasExited) { throw "App exited early with code $($p.ExitCode)" }
    $cond = New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ProcessIdProperty, $p.Id)
    $win = $root.FindFirst([System.Windows.Automation.TreeScope]::Children, $cond)
}
if (-not $win) { Shot "00-no-window"; throw "Main window not found" }
Write-Host "Window: $($win.Current.Name)"
try { $win.GetCurrentPattern([System.Windows.Automation.WindowPattern]::Pattern).SetWindowVisualState([System.Windows.Automation.WindowVisualState]::Maximized) } catch {}
Start-Sleep -Seconds 8
Shot "01-start"

function FindById([string]$id) {
    $c = New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::AutomationIdProperty, $id)
    return $win.FindFirst([System.Windows.Automation.TreeScope]::Descendants, $c)
}

$scan = FindById "ScanButton"
if (-not $scan) { throw "ScanButton not found" }
$scan.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke()
Write-Host "Scan started"
for ($t = 0; $t -lt $ScanSeconds; $t += 5) {
    Start-Sleep -Seconds 5
    if ($p.HasExited) { throw "App crashed during scan (exit $($p.ExitCode))" }
    if ((FindById "ScanButton").Current.IsEnabled) { Write-Host "Scan finished after ~$t s"; break }
}
Start-Sleep -Seconds 15
$status = FindById "StatusText"
if ($status) { Write-Host "Status: $($status.Current.Name)" }
Shot "02-after-scan-fixes"

$tabCond = New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty, [System.Windows.Automation.ControlType]::TabItem)
$tabs = $win.FindAll([System.Windows.Automation.TreeScope]::Descendants, $tabCond)
$n = 3
foreach ($tab in $tabs) {
    if ($n -eq 3) { $n++; continue } # the first tab has already been captured
    $tab.GetCurrentPattern([System.Windows.Automation.SelectionItemPattern]::Pattern).Select()
    Start-Sleep -Seconds 3
    Shot ("{0:00}-tab" -f $n)
    $n++
}
if ($p.HasExited) { throw "App exited unexpectedly" }
Stop-Process -Id $p.Id -Force
Write-Host "UI SMOKE OK"
