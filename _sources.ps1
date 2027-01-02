<#
  Shared by build.ps1, check.ps1, crawl.ps1, preview.ps1 and emulator.ps1 (dot-sourced). Finds the toolchain and
  defines the two source sets.

  Where the tools are looked for, first hit wins:
    JDK          ..\tools\jdk17\<jdk folder>   then $env:JAVA_HOME      then the javac on PATH
    Android SDK  ..\tools\android-sdk          then $env:ANDROID_HOME   then $env:ANDROID_SDK_ROOT
                 (inside it: the newest build-tools and the newest platform installed)
    adb          ..\tools\platform-tools       then <sdk>\platform-tools then the adb on PATH

  Every script needs the JDK, so it is found right here ($jdk). Only the APK side needs the Android SDK: the scripts
  that compile against android.jar call Find-AndroidSdk themselves, the desktop ones never do.

  Device-only files use Android APIs that the desktop stand-ins (preview/shim) do not provide; they are compiled only
  for the APK. Everything else in src/ must compile on both sides. Add a file name here when you create a device-only class.
#>
$root     = $PSScriptRoot
$toolsDir = [IO.Path]::GetFullPath((Join-Path $root "..\tools"))

# "ANDROID_HOME (not set)" or "ANDROID_HOME=C:\sdk", for the messages below
function Show-EnvVar([string] $name) {
    $value = [Environment]::GetEnvironmentVariable($name)
    if ($value) { "$name=$value" } else { "$name (not set)" }
}

# The JDK folder (the one that holds bin\javac.exe).
function Find-Jdk {
    $local = Join-Path $toolsDir "jdk17"
    if (Test-Path $local) {
        $hit = Get-ChildItem $local -Directory | Where-Object { Test-Path (Join-Path $_.FullName "bin\javac.exe") } | Select-Object -First 1
        if ($hit) { return $hit.FullName }
    }
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe"))) { return $env:JAVA_HOME.TrimEnd('\', '/') }
    $onPath = Get-Command javac -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($onPath) {
        # The javac on PATH can be a small launcher outside any JDK folder, so ask it where its JDK lives.
        $said = & $onPath.Source "-J-XshowSettings:properties" -version 2>&1 | ForEach-Object { "$_" }
        $line = $said | Where-Object { $_ -match '^\s*java\.home = ' } | Select-Object -First 1
        if ($line) {
            $javaHome = ($line -replace '^\s*java\.home = ', '').Trim()
            if (Test-Path (Join-Path $javaHome "bin\javac.exe")) { return $javaHome }
        }
    }
    throw "JDK not found: looked for $local\<jdk folder>\bin\javac.exe, then $(Show-EnvVar JAVA_HOME), then javac on PATH. Unpack a JDK 17 there or set JAVA_HOME to one."
}

# The Android SDK: its folder, the newest build-tools in it and the newest platform's android.jar.
function Find-AndroidSdk {
    $places = @(
        @{ Label = (Join-Path $toolsDir "android-sdk"); Dir = (Join-Path $toolsDir "android-sdk") },
        @{ Label = (Show-EnvVar ANDROID_HOME);          Dir = $env:ANDROID_HOME },
        @{ Label = (Show-EnvVar ANDROID_SDK_ROOT);      Dir = $env:ANDROID_SDK_ROOT }
    )
    $looked = @()
    foreach ($place in $places) {
        $dir = $place.Dir
        if (-not $dir) { $looked += $place.Label; continue }
        if (-not (Test-Path $dir)) { $looked += "$($place.Label) (no such folder)"; continue }
        # newest first; a release beats a release candidate of the same number
        $buildTools = Get-ChildItem (Join-Path $dir "build-tools") -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '^\d+(\.\d+){1,3}' -and (Test-Path (Join-Path $_.FullName "aapt2.exe")) -and (Test-Path (Join-Path $_.FullName "core-lambda-stubs.jar")) } |
            Sort-Object @{ Expression = { $null = $_.Name -match '^\d+(\.\d+){1,3}'; [version] $Matches[0] } }, @{ Expression = { $_.Name -notmatch '-' } } |
            Select-Object -Last 1
        $platform = Get-ChildItem (Join-Path $dir "platforms") -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '^android-\d+' -and (Test-Path (Join-Path $_.FullName "android.jar")) } |
            Sort-Object @{ Expression = { $null = $_.Name -match '^android-(\d+)(\.(\d+))?'; [version] ("{0}.{1}" -f $Matches[1], $(if ($Matches[3]) { $Matches[3] } else { 0 })) } } |
            Select-Object -Last 1
        if (-not $buildTools) { $looked += "$($place.Label) (no build-tools\<version> with aapt2.exe)"; continue }
        if (-not $platform)   { $looked += "$($place.Label) (no platforms\android-<N>\android.jar)"; continue }
        return [pscustomobject] @{
            Dir         = $dir.TrimEnd('\', '/')
            BuildTools  = $buildTools.FullName
            AndroidJar  = Join-Path $platform.FullName "android.jar"
            # javac needs these stubs next to android.jar to compile lambdas (d8 then rewrites them for API 17)
            LambdaStubs = Join-Path $buildTools.FullName "core-lambda-stubs.jar"
        }
    }
    throw "Android SDK not found: looked in $($looked -join ', then '). It needs one build-tools version and one platform; set ANDROID_HOME to an SDK that has them."
}

# adb.exe, only for build.ps1 -Install. $sdkDir: the folder Find-AndroidSdk settled on.
function Find-Adb([string] $sdkDir) {
    $tried = @((Join-Path $toolsDir "platform-tools\adb.exe"))
    if ($sdkDir) { $tried += Join-Path $sdkDir "platform-tools\adb.exe" }
    foreach ($exe in $tried) { if (Test-Path $exe) { return $exe } }
    $onPath = Get-Command adb -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($onPath) { return $onPath.Source }
    throw "adb not found: looked for $($tried -join ', then '), then adb on PATH. Install the SDK platform-tools or put adb on PATH."
}

# A folder typed on the command line, as a full path Java can take. Java resolves relative paths against the process
# folder, which is not always PowerShell's. A trailing backslash goes: before the closing quote that PowerShell adds
# around a path with a space, it would reach java.exe as an escaped quote and the folder would not be found.
function Get-FullFolder([string] $path) {
    $full = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($path)
    if ($full.Length -gt 3) { $full = $full.TrimEnd('\', '/') }      # "C:\" keeps its backslash
    $full
}

# -Music (or -Movies) as typed: stops the script when it is not a folder, instead of quietly showing the demo library.
function Get-MusicFolder([string] $typed, [string] $kind = "Music") {
    $full = Get-FullFolder $typed
    if (-not (Test-Path -LiteralPath $full -PathType Container)) { throw "$kind folder not found: $full" }
    $full
}

$jdk        = Find-Jdk
$deviceOnly = @("MainActivity.java", "MediaLibrary.java", "AndroidPlayer.java", "AndroidVideo.java", "MediaButtons.java", "ScreenOff.java", "Unplugged.java", "CableIn.java",
                "AndroidTuner.java", "FMRadioNative.java")

$appSources     = @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java | Select-Object -ExpandProperty FullName)
$desktopSources = @(Get-ChildItem (Join-Path $root "preview") -Recurse -Filter *.java | Select-Object -ExpandProperty FullName) +
                  @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java | Where-Object { $deviceOnly -notcontains $_.Name } | Select-Object -ExpandProperty FullName)
