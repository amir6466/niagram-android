$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$JniDir = Split-Path -Parent $ScriptDir
$NdkDir = if ($env:ANDROID_NDK_HOME) { $env:ANDROID_NDK_HOME } else { throw "Set ANDROID_NDK_HOME before building." }
$LlvmBin = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin"

$Clang = Join-Path $LlvmBin "aarch64-linux-android23-clang.cmd"
$Lld = Join-Path $LlvmBin "ld.lld.exe"
$Objcopy = Join-Path $LlvmBin "llvm-objcopy.exe"
$Ar = Join-Path $LlvmBin "llvm-ar.exe"

foreach ($tool in @($Clang, $Lld, $Objcopy, $Ar)) {
    if (-not (Test-Path $tool)) {
        throw "Required NDK tool not found: $tool"
    }
}

$Target = "aarch64-linux-android"
$TargetDir = Join-Path $ScriptDir "target"
$env:CARGO_TARGET_DIR = $TargetDir
$env:CC_aarch64_linux_android = $Clang
$env:AR_aarch64_linux_android = $Ar
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $Clang
$env:RUSTFLAGS = "--cfg aes_armv8 -Cdebuginfo=0"

Push-Location $ScriptDir
try {
    cargo build --lib --release --target $Target
    if ($LASTEXITCODE -ne 0) { throw "cargo build failed with exit $LASTEXITCODE" }
} finally {
    Pop-Location
}

$RawLib = Join-Path $TargetDir "$Target\release\libniagram_rust.a"
if (-not (Test-Path $RawLib)) { throw "Cargo output missing: $RawLib" }

$Prelinked = Join-Path $TargetDir "$Target\release\niagram_rust.o"
& $Lld -r --whole-archive $RawLib -o $Prelinked
if ($LASTEXITCODE -ne 0) { throw "ld.lld -r failed with exit $LASTEXITCODE" }

# Localize Rust std/alloc symbols so libniagram_rust.a links cleanly alongside libtlottie.a and libwallet_engine.a.
& $Objcopy --wildcard `
    --keep-global-symbol='tinyasr_*' `
    --keep-global-symbol='tinylid_*' `
    --keep-global-symbol='niagram_rust_*' `
    --keep-global-symbol='Java_*' `
    $Prelinked
if ($LASTEXITCODE -ne 0) { throw "llvm-objcopy failed with exit $LASTEXITCODE" }

$OutDir = Join-Path $JniDir "prebuild\lib\arm64-v8a"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$OutLib = Join-Path $OutDir "libniagram_rust.a"
if (Test-Path $OutLib) { Remove-Item -Force $OutLib }
& $Ar rcD $OutLib $Prelinked
if ($LASTEXITCODE -ne 0) { throw "llvm-ar failed with exit $LASTEXITCODE" }
& $Ar s $OutLib

Write-Output "Built localized archive: $OutLib ($((Get-Item $OutLib).Length) bytes)"
