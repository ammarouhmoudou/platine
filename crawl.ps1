<#
  Navigation crawl: compiles the real app code (everything in src/ except the device-only files, see _sources.ps1)
  against preview/shim and runs NavCrawl, which presses every row of every menu in Noir and Blanc, with the demo
  library, a real one, an empty one and a player still reading its music. Needs only a JDK, and writes nothing but its
  class files (.emulator\crawl-classes) and hundreds of tiny movie and subtitle files, in a temporary folder it
  removes at the end.

    .\crawl.ps1                      # real library: $env:CLASSIC_MUSIC, else %USERPROFILE%\Music\Y1-backup\Music (skipped when there is none)
    .\crawl.ps1 -Music D:\Music      # another music folder
    .\crawl.ps1 -Shots C:\some\dir   # also saves a picture of every screen (demo library, both looks) and contact sheets of nine

  Exit code = the crawler's: 0 when every row did something and nothing crashed, 1 otherwise.
#>
param([string] $Music, [string] $Shots)
$ErrorActionPreference = "Continue"
. (Join-Path $PSScriptRoot "_sources.ps1")
if ($Music) { $Music = Get-MusicFolder $Music }
elseif ($env:CLASSIC_MUSIC) { $Music = Get-FullFolder $env:CLASSIC_MUSIC }
$out = Join-Path $root ".emulator\crawl-classes"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force $out | Out-Null
& "$jdk\bin\javac.exe" -encoding UTF-8 -Xlint:-options -d $out @desktopSources
if ($LASTEXITCODE) { throw "javac (crawl) failed" }
$run = @("-cp", $out, "app.classic.NavCrawl")
if ($Music) { $run += $Music }
if ($Shots) { $run += "--shots", (Get-FullFolder $Shots) }
& "$jdk\bin\java.exe" @run
exit $LASTEXITCODE
