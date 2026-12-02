param(
    [switch]$Install
)
$ErrorActionPreference = "Stop"

$ProjectDir = $PSScriptRoot
if (-not $env:JAVA_HOME) { throw "Please set JAVA_HOME (JDK 11+)" }
$Javac     = "$env:JAVA_HOME\bin\javac.exe"
$SdkRoot   = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { throw "Please set ANDROID_HOME" }
$BuildTools = "$SdkRoot\build-tools\36.1.0"
$Aapt2     = "$BuildTools\aapt2.exe"
$D8        = "$BuildTools\d8.bat"
$Zipalign  = "$BuildTools\zipalign.exe"
$Apksigner = "$BuildTools\apksigner.bat"
$AndroidJar = "$SdkRoot\platforms\android-36\android.jar"
$Adb       = "$SdkRoot\platform-tools\adb.exe"
$Keystore  = if ($env:FLIPHALO_KS) { $env:FLIPHALO_KS } else { "$ProjectDir\tools\fliphalo.keystore" }
$KsPass    = if ($env:FLIPHALO_KS_PASS) { $env:FLIPHALO_KS_PASS } else { throw "Please set FLIPHALO_KS_PASS" }
$KeyAlias  = if ($env:FLIPHALO_KEY_ALIAS) { $env:FLIPHALO_KEY_ALIAS } else { "fliphalo" }
$KeyPass   = if ($env:FLIPHALO_KEY_PASS) { $env:FLIPHALO_KEY_PASS } else { $KsPass }
$XposedSrc = "$ProjectDir\tools\api-82.jar"
if (-not (Test-Path $Keystore)) { throw "Keystore not found: $Keystore (set FLIPHALO_KS or generate a local keystore in tools/fliphalo.keystore)" }

# Stage into pure-ASCII temp directory so aapt2/d8 never choke on non-ASCII Windows paths
$Stage = "$env:TEMP\fliphalo_build"
if (Test-Path $Stage) { Remove-Item -Recurse -Force $Stage }
New-Item -ItemType Directory -Force -Path "$Stage\gen", "$Stage\obj", "$Stage\dex", "$Stage\res_flat" | Out-Null
Copy-Item -Recurse -Force "$ProjectDir\app" "$Stage\app"
Copy-Item -Force $Keystore "$Stage\fliphalo.keystore"
Copy-Item -Force $XposedSrc "$Stage\api-82.jar"
$XposedJar = "$Stage\api-82.jar"

# Read version info from AndroidManifest.xml
[xml]$manifest = Get-Content "$Stage\app\src\main\AndroidManifest.xml"
$vCode = $manifest.manifest.GetAttribute("versionCode", "http://schemas.android.com/apk/res/android")
$vName = $manifest.manifest.GetAttribute("versionName", "http://schemas.android.com/apk/res/android")

# 1. Compile resources with aapt2
& $Aapt2 compile --dir "$Stage\app\src\main\res" -o "$Stage\res_flat\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

# 2. Link resources + generate R.java (omit -A here because Windows aapt2 embeds '\' in nested asset zip paths!)
& $Aapt2 link `
    -I $AndroidJar `
    --manifest "$Stage\app\src\main\AndroidManifest.xml" `
    --java "$Stage\gen" `
    --auto-add-overlay `
    -o "$Stage\unsigned_base.apk" `
    "$Stage\res_flat\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

# 3. Compile Java sources (Xposed api-82.jar as compileOnly)
$javaFiles = @(Get-ChildItem -Recurse "$Stage\app\src\main\java", "$Stage\gen" -Filter "*.java" | ForEach-Object { $_.FullName })
& $Javac -encoding UTF-8 -source 11 -target 11 -classpath "$AndroidJar;$XposedJar" -d "$Stage\obj" $javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

# 4. Dex with d8
$classFiles = @(Get-ChildItem -Recurse "$Stage\obj" -Filter "*.class" | ForEach-Object { $_.FullName })
& $D8 --min-api 30 --lib $AndroidJar --lib $XposedJar --output "$Stage\dex" $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

# 5. Merge classes.dex + POSIX-normalized assets/ into aapt2's untouched base APK (keeps resources.arsc 100% R+ compliant!)
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
Copy-Item -Force "$Stage\unsigned_base.apk" "$Stage\unaligned.apk"
$zip = [System.IO.Compression.ZipFile]::Open("$Stage\unaligned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    foreach ($dex in Get-ChildItem "$Stage\dex" -Filter "*.dex") {
        $entry = $zip.GetEntry($dex.Name)
        if ($entry) { $entry.Delete() }
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dex.FullName, $dex.Name, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
    $assetsRoot = (Resolve-Path "$Stage\app\src\main\assets").Path
    foreach ($f in Get-ChildItem -Recurse -File $assetsRoot) {
        $rel = $f.FullName.Substring($assetsRoot.Length + 1).Replace('\', '/')
        $entryName = "assets/$rel"
        $old = $zip.GetEntry($entryName)
        if ($old) { $old.Delete() }
        $lvl = if ($entryName.EndsWith('.webp') -or $entryName.EndsWith('.png')) {
            [System.IO.Compression.CompressionLevel]::NoCompression
        } else {
            [System.IO.Compression.CompressionLevel]::Optimal
        }
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $f.FullName, $entryName, $lvl) | Out-Null
    }
} finally {
    $zip.Dispose()
}

# 6. Zipalign + Sign
& $Zipalign -f 4 "$Stage\unaligned.apk" "$Stage\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$OutDir = "$ProjectDir\release\$vCode-$vName"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$OutApk = "$OutDir\FlipHalo_v$vName.apk"

& $Apksigner sign --ks "$Stage\fliphalo.keystore" --ks-pass "pass:$KsPass" --ks-key-alias $KeyAlias --key-pass "pass:$KeyPass" --out "$Stage\signed.apk" "$Stage\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Copy-Item -Force "$Stage\signed.apk" $OutApk
$sz = (Get-Item $OutApk).Length
Write-Host "BUILD_OK $sz bytes -> $OutApk"

if ($Install) {
    & $Adb install -r $OutApk
}
