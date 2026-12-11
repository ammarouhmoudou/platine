<#
  Navigation crawl: compiles the real app code (everything in src/ except the device-only files, see _sources.ps1)
  against preview/shim and runs NavCrawl, which presses every row of every menu in Noir and Blanc, with the demo
  library, a real one, an empty one and a player still reading its music. Needs only a JDK, and writes nothing but its class files (.emulator\crawl-classes).

    .\crawl.ps1                      # real library: $env:CLASSIC_MUSIC, else %USERPROFILE%\Music\Y1-backup\Music (skipped when there is none)
    .\crawl.ps1 -Music D:\Music      # another music folder
    .\crawl.ps1 -Shots C:\some\dir   # also saves a picture of every screen (demo library, both looks) and contact sheets of nine

  Exit code = the crawler's: 0 when every row did something and nothing crashed, 1 otherwise.
#>
param([string] $Music, [string] $Shots)
$ErrorActionPreference = "Continue"
. (Join-Path $PSScriptRoot "_sources.ps1")
$out = Join-Path $root ".emulator\crawl-classes"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force $out | Out-Null
& "$jdk\bin\javac.exe" -encoding UTF-8 -Xlint:-options -d $out @desktopSources
if ($LASTEXITCODE) { throw "javac (crawl) failed" }
if (-not $Music -and $env:CLASSIC_MUSIC) { $Music = $env:CLASSIC_MUSIC }
# Java resolves relative paths against the process folder, which is not always PowerShell's: hand it full paths.
$full = { param($p) $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($p) }
$run = @("-cp", $out, "app.classic.NavCrawl")
if ($Music) { $run += & $full $Music }
if ($Shots) { $run += "--shots", (& $full $Shots) }
& "$jdk\bin\java.exe" @run
exit $LASTEXITCODE
