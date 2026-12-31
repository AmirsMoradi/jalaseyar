param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string[]]$Abis = @('arm64-v8a', 'x86_64')
)
$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot 'build/asr'
New-Item -ItemType Directory -Force $root | Out-Null
$archive = Join-Path $root 'pinned.tar.gz'
if (!(Test-Path $archive)) {
    Invoke-WebRequest 'https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/v1.8.3' -OutFile $archive
}
if ((Get-FileHash $archive).Hash -ne '870BA21409CDF66697DC4DB15EBDB13BC67037D76C7CC63756C81471D8F1731A') {
    throw 'Unexpected whisper.cpp archive'
}
tar.exe -xf $archive -C $root
if ($LASTEXITCODE) { throw 'Extraction failed' }
$cmake = Join-Path $Sdk 'cmake/3.22.1/bin'
$ndk = Join-Path $Sdk 'ndk/27.2.12479018'
$source = Join-Path $root 'whisper.cpp-1.8.3'
$src = Join-Path $PSScriptRoot 'app/src/main'
foreach ($abi in $Abis) {
    if ($abi -notin 'arm64-v8a','x86_64') { throw 'Unsupported ABI' }
    $dir = Join-Path $root $abi
    & "$cmake/cmake.exe" -S "$src/cpp" -B $dir -G Ninja "-DCMAKE_MAKE_PROGRAM=$cmake/ninja.exe" `
        "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DANDROID_ABI=$abi" `
        "-DANDROID_PLATFORM=android-26" "-DANDROID_STL=c++_static" "-DWHISPER_SOURCE=$source" `
        "-DCMAKE_BUILD_TYPE=Release" "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
    if ($LASTEXITCODE) { throw 'CMake failed' }
    & "$cmake/cmake.exe" --build $dir --parallel 5 --target jalase_asr
    if ($LASTEXITCODE) { throw 'Native build failed' }
    $dest = Join-Path $src "jniLibs/$abi"
    New-Item -ItemType Directory -Force $dest | Out-Null
    & "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded `
        "$dir/libjalase_asr.so" -o "$dest/libjalase_asr.so"
    if ($LASTEXITCODE) { throw 'Stripping failed' }
    if ($abi -eq 'arm64-v8a') {
        & "$cmake/cmake.exe" --build $dir --target jalase_cpu
        if ($LASTEXITCODE) { throw 'CPU feature probe failed' }
        Copy-Item "$dir/libjalase_cpu.so" $dest
        $fast = Join-Path $root 'arm64-dotprod'
        & "$cmake/cmake.exe" -S "$src/cpp" -B $fast -G Ninja "-DCMAKE_MAKE_PROGRAM=$cmake/ninja.exe" `
            "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DANDROID_ABI=$abi" `
            "-DANDROID_PLATFORM=android-26" "-DANDROID_STL=c++_static" "-DWHISPER_SOURCE=$source" `
            "-DGGML_CPU_ARM_ARCH=armv8-a+dotprod+fp16" "-DCMAKE_BUILD_TYPE=Release" `
            "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
        if ($LASTEXITCODE) { throw 'Fast build setup failed' }
        & "$cmake/cmake.exe" --build $fast --parallel 5 --target jalase_asr
        if ($LASTEXITCODE) { throw 'Fast build failed' }
        & "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded `
            "$fast/libjalase_asr.so" -o "$dest/libjalase_fast.so"
        if ($LASTEXITCODE) { throw 'Stripping failed' }
    }
}
