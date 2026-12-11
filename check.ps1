<#
  Compile check only, safe to run while other builds or the emulator are running: it writes nothing but class files
  into the folder you give it.

    .\check.ps1 -Out C:\some\scratch\dir              # both source sets
    .\check.ps1 -Out C:\some\scratch\dir -Only desktop # shared code + preview/emulator against the desktop stand-ins
    .\check.ps1 -Out C:\some\scratch\dir -Only android # everything in src/ against android.jar (what the APK compiles)

  Exit code 0 = both compiled. Desktop classes land in <Out>\desktop (runnable: java -cp <Out>\desktop app.classic.<Main>).
#>
param([Parameter(Mandatory = $true)][string] $Out, [ValidateSet("both", "desktop", "android")][string] $Only = "both")
$ErrorActionPreference = "Continue"
. (Join-Path $PSScriptRoot "_sources.ps1")
if ($Only -ne "desktop") { $sdk = Find-AndroidSdk }   # the desktop side needs only the JDK
$fail = 0
if ($Only -ne "android") {
    $d = Join-Path $Out "desktop"
    if (Test-Path $d) { Remove-Item $d -Recurse -Force }
    New-Item -ItemType Directory -Force $d | Out-Null
    & "$jdk\bin\javac.exe" -encoding UTF-8 -Xlint:-options -d $d @desktopSources
    if ($LASTEXITCODE) { Write-Host "DESKTOP COMPILE FAILED"; $fail = 1 } else { Write-Host "desktop ok -> $d" }
}
if ($Only -ne "desktop") {
    $a = Join-Path $Out "android"
    if (Test-Path $a) { Remove-Item $a -Recurse -Force }
    New-Item -ItemType Directory -Force $a | Out-Null
    & "$jdk\bin\javac.exe" -source 8 -target 8 -bootclasspath "$($sdk.AndroidJar);$($sdk.LambdaStubs)" -encoding UTF-8 -Xlint:-options -d $a @appSources
    if ($LASTEXITCODE) { Write-Host "ANDROID COMPILE FAILED"; $fail = 1 } else { Write-Host "android ok -> $a" }
}
exit $fail
