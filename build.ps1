# Build SmartCleaner.exe (single file, needs no .NET installed) on Windows.
# Requires the .NET 8 SDK: https://dotnet.microsoft.com/download/dotnet/8.0
dotnet test tests/SmartCleaner.Tests -c Release
dotnet publish src/SmartCleaner.App/SmartCleaner.App.csproj -c Release -o dist
Write-Host "Done: dist\SmartCleaner.exe"
