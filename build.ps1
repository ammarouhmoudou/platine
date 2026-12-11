<#
  Builds the Platine APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
  Needs a JDK and an Android SDK (one build-tools version, one platform). _sources.ps1 finds them: ..\tools first,
  else JAVA_HOME / ANDROID_HOME, and it says what is missing. Developed with JDK 17, build-tools 34.0.0, platform 34.

    .\build.ps1            # build  -> build\Classic.apk
    .\build.ps1 -Install   # build, then adb install on the connected Y1
#>
param([switch] $Install)
# Native tools print notes on stderr; exit codes are checked by hand below, so don't let PowerShell stop on them.
$ErrorActionPreference = "Continue"
. (Join-Path $PSScriptRoot "_sources.ps1")   # $root, $jdk and the Find-* functions
$sdk   = Find-AndroidSdk
$bt    = $sdk.BuildTools
$androidJar = $sdk.AndroidJar
if ($Install) { $adb = Find-Adb $sdk.Dir }   # looked up before the build, so a missing adb stops it at once
$build = Join-Path $root "build"
$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"

if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force "$build\gen", "$build\classes", "$build\dex" | Out-Null

Write-Host "1/6 resources"
& "$bt\aapt2.exe" compile --dir (Join-Path $root "res") -o "$build\res.zip"
if ($LASTEXITCODE) { throw "aapt2 compile failed" }
& "$bt\aapt2.exe" link -o "$build\unaligned.apk" -I $androidJar --manifest (Join-Path $root "AndroidManifest.xml") -R "$build\res.zip" --java "$build\gen" --auto-add-overlay
if ($LASTEXITCODE) { throw "aapt2 link failed" }

Write-Host "2/6 javac"
$sources = Get-ChildItem (Join-Path $root "src"), "$build\gen" -Recurse -Filter *.java | Select-Object -ExpandProperty FullName
# core-lambda-stubs: javac needs it next to android.jar to compile lambdas (d8 then rewrites them for API 17)
& "$jdk\bin\javac.exe" -source 8 -target 8 -bootclasspath "$androidJar;$($sdk.LambdaStubs)" -encoding UTF-8 -Xlint:-options -d "$build\classes" @sources
if ($LASTEXITCODE) { throw "javac failed" }

Write-Host "3/6 dex"
& "$jdk\bin\jar.exe" cf "$build\classes.jar" -C "$build\classes" .
& "$bt\d8.bat" --release --min-api 17 --lib $androidJar --output "$build\dex" "$build\classes.jar"
if ($LASTEXITCODE) { throw "d8 failed" }

Write-Host "4/6 package"
& "$jdk\bin\jar.exe" uf "$build\unaligned.apk" -C "$build\dex" classes.dex
if ($LASTEXITCODE) { throw "adding classes.dex failed" }

Write-Host "5/6 align + sign"
& "$bt\zipalign.exe" -f -p 4 "$build\unaligned.apk" "$build\aligned.apk"
if ($LASTEXITCODE) { throw "zipalign failed" }
$ks = Join-Path $root "debug.keystore"
if (-not (Test-Path $ks)) {
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $ks -storepass android -keypass android -alias classic -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Classic dev" | Out-Null
}
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --min-sdk-version 17 --out "$build\Classic.apk" "$build\aligned.apk"
if ($LASTEXITCODE) { throw "apksigner failed" }

Write-Host "6/6 done: $build\Classic.apk ($([math]::Round((Get-Item "$build\Classic.apk").Length / 1KB)) KB)"

if ($Install) {
    & $adb install -r "$build\Classic.apk"
}
