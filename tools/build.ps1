#requires -Version 7.0
<#
    NetProbe 构建脚本（不依赖 Gradle / AGP）
    用法： pwsh -File .\tools\build.ps1
#>
param(
    [string]$Sdk      = "C:\Android",
    [string]$JavaHome = "C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot",
    [string]$VersionName = "1.0",
    [int]$VersionCode = 1
)

$ErrorActionPreference = "Stop"

$Proj     = Split-Path -Parent $PSScriptRoot
$App      = Join-Path $Proj "app\src\main"
$Build    = Join-Path $Proj "build"
$Bt       = Join-Path $Sdk "build-tools\35.0.0"
$Aj       = Join-Path $Sdk "platforms\android-34\android.jar"
$OutApk   = Join-Path $Proj "NetProbe-$VersionName.apk"
$Ks       = Join-Path $Proj "debug.keystore"

$env:JAVA_HOME = $JavaHome
$Java  = Join-Path $JavaHome "bin\javac.exe"
$Jar   = Join-Path $JavaHome "bin\jar.exe"
$KeyT  = Join-Path $JavaHome "bin\keytool.exe"

foreach ($p in @($Bt, $Aj, $Java)) {
    if (-not (Test-Path $p)) { throw "缺少构建组件：$p" }
}

if (Test-Path $Build) { Remove-Item -Recurse -Force $Build }
New-Item -ItemType Directory -Force -Path $Build | Out-Null
New-Item -ItemType Directory -Force -Path "$Build\classes" | Out-Null
New-Item -ItemType Directory -Force -Path "$Build\dex" | Out-Null

# 1) 编译资源
"==> aapt2 compile"
& "$Bt\aapt2.exe" compile --dir "$App\res" -o "$Build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile 失败" }

# 2) 链接资源 + 生成基础 APK
"==> aapt2 link"
& "$Bt\aapt2.exe" link `
    -o "$Build\base.apk" `
    -I "$Aj" `
    --manifest "$App\AndroidManifest.xml" `
    --min-sdk-version 24 `
    --target-sdk-version 29 `
    --version-code $VersionCode `
    --version-name $VersionName `
    "$Build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link 失败" }

# 3) 编译 Java
"==> javac"
$sources = Get-ChildItem -Path "$App\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$srcList = Join-Path $Build "sources.txt"
$sources | Set-Content -Path $srcList -Encoding UTF8
& $Java -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:none `
    -classpath "$Aj" -d "$Build\classes" "@$srcList"
if ($LASTEXITCODE -ne 0) { throw "javac 编译失败" }

# 4) 打包 class -> jar（供 d8 使用）
"==> jar"
& $Jar cf "$Build\classes.jar" -C "$Build\classes" .
if ($LASTEXITCODE -ne 0) { throw "jar 打包失败" }

# 5) dex
"==> d8"
& "$Bt\d8.bat" --release --min-api 24 --lib "$Aj" --output "$Build\dex" "$Build\classes.jar"
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }

# 6) 把 classes.dex 放进 APK
"==> package dex"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$Build\base.apk", 'Update')
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, "$Build\dex\classes.dex", "classes.dex", 'Optimal') | Out-Null
} finally {
    $zip.Dispose()
}

# 7) 对齐
"==> zipalign"
& "$Bt\zipalign.exe" -f -p 4 "$Build\base.apk" "$Build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

# 8) 签名
if (-not (Test-Path $Ks)) {
    "==> 生成签名密钥"
    & $KeyT -genkeypair -v `
        -keystore $Ks -alias netprobe -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass netprobe123 -keypass netprobe123 `
        -dname "CN=NetProbe, OU=Ops, O=Hutchison, L=Macau, C=MO" 2>&1 | Out-Null
}

"==> apksigner"
& "$Bt\apksigner.bat" sign `
    --ks $Ks --ks-key-alias netprobe `
    --ks-pass pass:netprobe123 --key-pass pass:netprobe123 `
    --out $OutApk "$Build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner 签名失败" }

"==> verify"
& "$Bt\apksigner.bat" verify --print-certs $OutApk
if ($LASTEXITCODE -ne 0) { throw "签名校验失败" }

"==> badging"
& "$Bt\aapt2.exe" dump badging $OutApk | Select-Object -First 12

$f = Get-Item $OutApk
"==> 完成：$($f.FullName)  $([math]::Round($f.Length/1KB,1)) KB"
