param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string[]]$Abis = @('arm64-v8a', 'x86_64')
)
$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot 'build/minutes'
New-Item -ItemType Directory -Force $root | Out-Null
$archive = Join-Path $root 'llama.tar.gz'
if (!(Test-Path $archive)) {
    Invoke-WebRequest 'https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b6500' -OutFile $archive
}
if ((Get-FileHash $archive).Hash -ne 'f2a188b194f25178460eecda7a7619b34d0b53421588faa2e6f0287a96674f28') {
    throw 'Unexpected llama.cpp archive'
}
tar.exe -xf $archive -C $root
if ($LASTEXITCODE) { throw 'Extraction failed' }
$cmake = Join-Path $Sdk 'cmake/3.22.1/bin'
$ndk = Join-Path $Sdk 'ndk/27.2.12479018'
$source = Join-Path $root 'llama.cpp-b6500'
$src = Join-Path $PSScriptRoot 'app/src/main'
foreach ($abi in $Abis) {
    if ($abi -notin 'arm64-v8a','x86_64') { throw 'Unsupported ABI' }
    $dir = Join-Path $root $abi
    & "$cmake/cmake.exe" -S "$src/cpp/minutes" -B $dir -G Ninja "-DCMAKE_MAKE_PROGRAM=$cmake/ninja.exe" `
        "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DANDROID_ABI=$abi" `
        "-DANDROID_PLATFORM=android-26" "-DANDROID_STL=c++_static" "-DLLAMA_SOURCE=$source" `
        "-DCMAKE_BUILD_TYPE=Release" "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
    if ($LASTEXITCODE) { throw 'CMake failed' }
    & "$cmake/cmake.exe" --build $dir --parallel 5 --target jalase_minutes
    if ($LASTEXITCODE) { throw 'Native build failed' }
    $dest = Join-Path $src "jniLibs/$abi"
    New-Item -ItemType Directory -Force $dest | Out-Null
    & "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded `
        "$dir/libjalase_minutes.so" -o "$dest/libjalase_minutes.so"
    if ($LASTEXITCODE) { throw 'Stripping failed' }
}
