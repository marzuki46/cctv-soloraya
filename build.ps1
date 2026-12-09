$ErrorActionPreference = "Stop"

$proj = "C:\Users\acer\cctv-android"
$sdk = "C:\Users\acer\AppData\Local\Android\Sdk"
$bt = Join-Path $sdk "build-tools\35.0.0"
$androidJar = Join-Path $sdk "platforms\android-35\android.jar"
$build = Join-Path $proj "build"
$out = Join-Path $proj "CCTV-Soloraya-v1.11.apk"

if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path (Join-Path $build "gen"), (Join-Path $build "classes"), (Join-Path $build "dex") | Out-Null

Write-Host "-- 1/7 compile resource (aapt2)"
& "$bt\aapt2.exe" compile --dir "$proj\app\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile gagal" }

Write-Host "-- 2/7 link resource + manifest + assets"
& "$bt\aapt2.exe" link -o "$build\base.apk" -I $androidJar `
    --manifest "$proj\app\AndroidManifest.xml" `
    -R "$build\res.zip" `
    -A "$proj\app\assets" `
    --java "$build\gen" `
    --auto-add-overlay `
    --min-sdk-version 23 --target-sdk-version 34
if ($LASTEXITCODE -ne 0) { throw "aapt2 link gagal" }

Write-Host "-- 3/7 compile Java"
$srcs = @()
$srcs += Get-ChildItem (Join-Path $proj "app\java") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$srcs += Get-ChildItem (Join-Path $build "gen") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 --release 8 -classpath $androidJar -d "$build\classes" $srcs
if ($LASTEXITCODE -ne 0) { throw "javac gagal" }

Write-Host "-- 4/7 dex (d8)"
$classFiles = Get-ChildItem (Join-Path $build "classes") -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$bt\d8.bat" --lib $androidJar --min-api 23 --output "$build\dex" $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 gagal" }

Write-Host "-- 5/7 sisipkan classes.dex"
Copy-Item "$build\base.apk" "$build\app.apk"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$build\app.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, "$build\dex\classes.dex", "classes.dex",
        [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
} finally {
    $zip.Dispose()
}

Write-Host "-- 6/7 zipalign"
& "$bt\zipalign.exe" -f -p 4 "$build\app.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign gagal" }

Write-Host "-- 7/7 tanda tangan (debug keystore)"
$ks = Join-Path $proj "debug.keystore"
if (!(Test-Path $ks)) {
    & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore $ks -storepass android `
        -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=Android Debug,O=Android,C=US" | Out-Null
}
if (Test-Path $out) { Remove-Item $out -Force }
& "$bt\apksigner.bat" sign --ks $ks --ks-key-alias androiddebugkey `
    --ks-pass pass:android --key-pass pass:android --min-sdk-version 23 `
    --out $out "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner gagal" }

& "$bt\apksigner.bat" verify --print-certs $out | Select-Object -First 6

Write-Host ""
& "$bt\aapt2.exe" dump badging $out | Select-Object -First 6
$f = Get-Item $out
Write-Host ""
Write-Host ("SELESAI: {0} ({1:N2} MB)" -f $f.FullName, ($f.Length / 1MB))
