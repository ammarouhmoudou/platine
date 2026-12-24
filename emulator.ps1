<#
  Browser emulator: compiles the real app code (everything in src/ except the device-only files, see _sources.ps1)
  against preview/shim (Java2D stand-ins for android.*) and serves it with a click wheel on http://127.0.0.1:8794/ .

    .\emulator.ps1            # then open http://127.0.0.1:8794/   (Ctrl+C to stop)
    .\emulator.ps1 -Port 8811 -Live   # another port; -Live serves preview\web directly (edits show on reload)
    .\emulator.ps1 -Music D:\Music    # another music folder (default: $env:CLASSIC_MUSIC, else %USERPROFILE%\Music\Y1-backup\Music)
    .\emulator.ps1 -Movies D:\Films   # another movie folder (default: the folder "Movies" next to the music folder, when there is one)

  Sound: the songs of the music folder play in the browser page; audiobooks are the MP3s of the folder "Audiobooks"
  next to it. With no MP3s there the emulator shows the demo library, which is silent.
  Movies: play in the page as well, as far as the browser can decode them. That says nothing about the Y1.

  A running emulator works from its own snapshot in .emulator\ (classes + web page), so building the APK, rendering
  previews or editing sources never breaks the instance that is running. Same caveat as the PNG preview: Segoe UI
  stands in for the Y1's Roboto.
#>
param([int] $Port = 8794, [switch] $Live, [string] $Music, [string] $Movies)
$ErrorActionPreference = "Continue"
if ($env:PORT -and -not $PSBoundParameters.ContainsKey("Port")) { $Port = [int] $env:PORT }   # PORT from the environment, if set
. (Join-Path $PSScriptRoot "_sources.ps1")
if ($Music) { $Music = Get-MusicFolder $Music }
if ($Movies) { $Movies = Get-MusicFolder $Movies "Movie" }
# Before anything is deleted: an emulator already running on this port works from the two folders emptied below.
$probe = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Loopback, $Port)
$probe.ExclusiveAddressUse = $true
try { $probe.Start() }
catch { throw "Port $Port cannot be used: an emulator may already be running on http://127.0.0.1:$Port/ . Stop it, or choose another port with -Port. ($($_.Exception.GetBaseException().Message))" }
finally { $probe.Stop() }
$home_ = Join-Path $root ".emulator"
$out   = Join-Path $home_ "classes-$Port"
$web   = Join-Path $home_ "web-$Port"
foreach ($d in $out, $web) { if (Test-Path $d) { Remove-Item $d -Recurse -Force }; New-Item -ItemType Directory -Force $d | Out-Null }
& "$jdk\bin\javac.exe" -encoding UTF-8 -d $out @desktopSources
if ($LASTEXITCODE) { throw "javac (emulator) failed" }
Copy-Item (Join-Path $root "preview\web\*") $web -Recurse -Force
if ($Live) { $web = Join-Path $root "preview\web" }
# JDK 17 on Windows opens an AF_UNIX loopback pipe for the server's selector; give it a short, plain folder.
$sock = Join-Path $home_ "sock"
New-Item -ItemType Directory -Force $sock | Out-Null
# Settings (prefs.properties): the usual port keeps them in .emulator; any other port gets its own folder, so a test run changes nothing.
$prefsHome = if ($Port -eq 8794) { $home_ } else { Join-Path $home_ "home-$Port" }
$run = @("-Djdk.net.unixdomain.tmpdir=$sock", "-Dclassic.web=$web", "-Dclassic.home=$prefsHome")
if ($Movies) { $run += "-Dclassic.movies=$Movies" }
$run += "-cp", $out, "app.classic.EmulatorMain", $root, "$Port"
if ($Music) { $run += $Music }
& "$jdk\bin\java.exe" @run
exit $LASTEXITCODE
