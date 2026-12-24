# Windows equivalent of build-android.sh. Run with -Sdk <Android SDK> if ANDROID_HOME is unset.
param([string]$Sdk = $env:ANDROID_HOME, [int]$Jobs = 2)
$ErrorActionPreference = 'Stop'
if (!$Sdk) { throw 'Set ANDROID_HOME or pass -Sdk <Android SDK directory>.' }

$root = (Resolve-Path "$PSScriptRoot/../..").Path
$work = "$root/.codex-artifacts/offline-translate"
$source = "$work/slimt"
$ndk = "$Sdk/ndk/29.0.14206865"
$bin = "$Sdk/cmake/3.22.1/bin"
$config = Get-Content -Raw "$root/app/build-logic/tasks-offline-translate.gradle.kts"
$revision = (Select-String -Path "$PSScriptRoot/build-android.sh" -Pattern '^COMMIT=([0-9a-f]{40})$').Matches[0].Groups[1].Value
if (!$revision) { throw 'Missing slimt revision in build-android.sh' }

function Run([string]$program) {
    & $program @args
    if ($LASTEXITCODE -ne 0) { throw "$program failed ($LASTEXITCODE)" }
}

if (!(Test-Path "$source/.git")) {
    Run git clone --no-checkout https://github.com/DavidVentura/slimt.git $source
    Run git -C $source -c core.autocrlf=false checkout --detach $revision
}
if ((Run git -C $source rev-parse HEAD) -ne $revision) {
    throw "Expected slimt $revision in $source. Check the existing checkout."
}
Run git -C $source -c core.autocrlf=false -c core.longpaths=true submodule update --init --recursive

foreach ($abi in 'arm64-v8a', 'x86_64') {
    $build = "$work/build-$abi"
    Run "$bin/cmake.exe" -S $PSScriptRoot -B $build -G Ninja "-DCMAKE_MAKE_PROGRAM=$bin/ninja.exe" `
        -DCMAKE_BUILD_TYPE=Release "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" `
        "-DANDROID_ABI=$abi" -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static "-DSLIMT_SOURCE_DIR=$source"
    Run "$bin/cmake.exe" --build $build --target cytranslate -j $Jobs
    $library = "$build/libcytranslate.so"
    $undefined = Run "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-nm.exe" -D --undefined-only $library |
        Where-Object { $_ -notmatch '@LIBC|@LIBDL|@LIBLOG| __android_log_' }
    if ($undefined) { throw "Unresolved symbols in ${library}: $undefined" }
    $hash = (Get-FileHash -LiteralPath $library -Algorithm SHA256).Hash.ToLowerInvariant()
    if (!$config.Contains(('"{0}" to "{1}"' -f $abi, $hash))) {
        throw "Unexpected SHA-256 for ${abi}: $hash; see tasks-offline-translate.gradle.kts"
    }
    New-Item -ItemType Directory -Force "$work/libs/$abi" | Out-Null
    Copy-Item -LiteralPath $library -Destination "$work/libs/$abi/libcytranslate.so"
    Write-Host "Verified $abi $hash"
}
