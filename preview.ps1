<#
  Desktop preview of the launcher: compiles the real app code (everything in src/ except the device-only files, see
  _sources.ps1) against small stand-ins for android.* (preview/shim, Java2D underneath) and renders every screen in
  Noir and Blanc.

    .\preview.ps1     # -> design\preview\*.png and design\preview\sheet-noir-blanc.png

  Fonts: the Y1 uses Roboto; the PC has no Roboto, so the preview draws with Segoe UI (close, not identical).
#>
$ErrorActionPreference = "Continue"
. (Join-Path $PSScriptRoot "_sources.ps1")
$out = Join-Path $root ".emulator\preview-classes"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force $out | Out-Null
& "$jdk\bin\javac.exe" -encoding UTF-8 -d $out @desktopSources
if ($LASTEXITCODE) { throw "javac (preview) failed" }
& "$jdk\bin\java.exe" -cp $out app.classic.PreviewMain (Join-Path $root "design\preview")
if ($LASTEXITCODE) { throw "preview render failed" }
