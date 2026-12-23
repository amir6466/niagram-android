$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot.Replace('\','/')
$cm = "$env:ANDROID_HOME/cmake/3.22.1/bin".Replace('\','/')
$ndk = "$env:ANDROID_HOME/ndk/27.2.12479018".Replace('\','/')
& "$cm/cmake.exe" -S "$root/native" -B "$root/build" -G Ninja "-DCMAKE_MAKE_PROGRAM=$cm/ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DANDROID_ABI=arm64-v8a" "-DANDROID_PLATFORM=android-24" "-DCMAKE_BUILD_TYPE=Release" "-DSSR_SOURCE_ROOT=$root/source/shadowsocksr-native" "-DCMAKE_C_FLAGS=-ffile-prefix-map=$root=."
if ($LASTEXITCODE) {throw 'Configuration failed'}
& "$cm/cmake.exe" --build "$root/build" --target niagramssr --parallel 3
if ($LASTEXITCODE) {throw 'Build failed'}
$dest = "$root/../../TMessagesProj/src/main/jniLibs/arm64-v8a"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
Copy-Item "$root/build/libniagramssr.so" "$dest/libniagramssr.so"
