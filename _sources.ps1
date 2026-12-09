<#
  Shared by preview.ps1, emulator.ps1 and check.ps1 (dot-sourced). Defines the toolchain paths and the two source sets.

  Device-only files use Android APIs that the desktop stand-ins (preview/shim) do not provide; they are compiled only
  for the APK. Everything else in src/ must compile on both sides. Add a file name here when you create a device-only class.
#>
$root       = $PSScriptRoot
$jdk        = (Get-ChildItem (Join-Path $root "..\tools\jdk17") -Directory | Select-Object -First 1).FullName
$androidJar = Join-Path $root "..\tools\android-sdk\platforms\android-34\android.jar"
# javac needs these stubs next to android.jar to compile lambdas (d8 then rewrites them for API 17)
$lambdaStubs = Join-Path $root "..\tools\android-sdk\build-tools\34.0.0\core-lambda-stubs.jar"
$deviceOnly = @("MainActivity.java", "MediaLibrary.java", "AndroidPlayer.java", "MediaButtons.java")

$appSources     = @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java | Select-Object -ExpandProperty FullName)
$desktopSources = @(Get-ChildItem (Join-Path $root "preview") -Recurse -Filter *.java | Select-Object -ExpandProperty FullName) +
                  @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java | Where-Object { $deviceOnly -notcontains $_.Name } | Select-Object -ExpandProperty FullName)
