# 构建「远程管理」启动壳 APK（用户应用形态，供当贝桌面显示）
$ErrorActionPreference = "Stop"
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch {}
$env:JAVA_HOME = "C:\dev\jdk17\jdk-17.0.13+11"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

$SDK   = "C:\dev\android-sdk"
$BT    = "$SDK\build-tools\34.0.0"
$AJAR  = "$SDK\platforms\android-35\android.jar"
$JAVAC = "$env:JAVA_HOME\bin\javac.exe"
$JAR   = "$env:JAVA_HOME\bin\jar.exe"

$ROOT  = "C:\Users\Administrator\Desktop\HACS\盒子远程管理\apk-gate"
$BUILD = "$ROOT\build"
$OUT   = "$ROOT\out"

Remove-Item -Recurse -Force $BUILD, $OUT -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$BUILD\res", "$BUILD\classes", "$BUILD\dex", "$BUILD\gen", $OUT | Out-Null

Write-Host "== 1. aapt2 compile =="
& "$BT\aapt2.exe" compile --dir "$ROOT\res" -o "$BUILD\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile 失败" }

Write-Host "== 2. aapt2 link =="
& "$BT\aapt2.exe" link -o "$BUILD\base.apk" -I $AJAR --manifest "$ROOT\AndroidManifest.xml" `
  -R "$BUILD\res.zip" --java "$BUILD\gen" --min-sdk-version 21 --target-sdk-version 28 --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link 失败" }

Write-Host "== 3. javac =="
$srcs = Get-ChildItem "$ROOT\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$rjava = Get-ChildItem "$BUILD\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& $JAVAC -encoding UTF-8 -source 8 -target 8 -bootclasspath $AJAR -classpath $AJAR -d "$BUILD\classes" $srcs $rjava 2>&1 | Where-Object { $_ -notmatch "bootstrap class path|source value 8|target value 8|已过时|deprecat" }
if ($LASTEXITCODE -ne 0) { throw "javac 失败" }

Write-Host "== 4. d8 =="
$classes = Get-ChildItem "$BUILD\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$BT\d8.bat" --release --min-api 21 --lib $AJAR --output "$BUILD\dex" @classes
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }

Write-Host "== 5. 组包 =="
Copy-Item "$BUILD\base.apk" "$BUILD\unsigned.apk"
& $JAR uf "$BUILD\unsigned.apk" -C "$BUILD\dex" classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar 打包失败" }

Write-Host "== 6. zipalign + 签名 =="
& "$BT\zipalign.exe" -f 4 "$BUILD\unsigned.apk" "$BUILD\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

$KS = "$ROOT\etgate.jks"
$PASS = "etremote2026"
& "$BT\apksigner.bat" sign --ks $KS --ks-key-alias etremote --ks-pass "pass:$PASS" --key-pass "pass:$PASS" `
  --v1-signing-enabled true --v2-signing-enabled true --out "$OUT\ETGate-1.0.0.apk" "$BUILD\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner 失败" }

& "$BT\apksigner.bat" verify "$OUT\ETGate-1.0.0.apk"
Get-Item "$OUT\ETGate-1.0.0.apk" | Select-Object Name, Length
