# Build on Windows

~~~powershell
git clone https://github.com/amir6466/niagram-android.git
Set-Location niagram-android
~~~

Use a short checkout path and PowerShell 7. Install Git, JDK 17, Android SDK command-line tools, platform-tools, platform android-36, build-tools 36.0.0, NDK 27.2.12479018, CMake 3.22.1 and stable Rust with edition 2024 support. Set JAVA_HOME and ANDROID_HOME. Run the commands from the checkout root. The wrapper uses Gradle 8.13.

## Private inputs

Create an app at [my.telegram.org](https://my.telegram.org) under API development tools. See [Telegram instructions](https://core.telegram.org/api/obtaining_api_id). Use your own numeric api_id and 32-character hexadecimal api_hash. Never publish either. In Firebase, register an Android app for org.niagram.messenger.classic and download its google-services.json.

Run once in a new private directory outside the clone.

~~~powershell
$cfg = Join-Path $HOME ".niagram-dev"
$api = "$cfg/outputs/Niagram/app"
$firebase = "$cfg/work/google-message-notifications/private"
New-Item -ItemType Directory -Path $api,$firebase -Force
Copy-Item niagram.local.properties.example "$api/niagram.local.properties" -Confirm
~~~

Fill in TELEGRAM_API_ID and TELEGRAM_API_HASH in the copy. Place google-services.json in the directory named by $firebase. Treat build outputs as sensitive because configuration is compiled into the app.

## Compile and install

~~~powershell
$env:ANDROID_NDK_HOME = "$env:ANDROID_HOME/ndk/27.2.12479018"
rustup target add aarch64-linux-android
cargo test --locked --lib --manifest-path TMessagesProj/jni/niagram-rust/Cargo.toml
pwsh -File third_party/niagram-ssr/build-arm64.ps1
if ($LASTEXITCODE) { throw 'Transport build failed' }
pwsh -File TMessagesProj/jni/niagram-rust/build.ps1
if ($LASTEXITCODE) { throw "Rust build failed" }
function Invoke-NiagramGradle {
    java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain "-PniagramOwnerWorkspace=$cfg" --max-workers=2 @args
    if ($LASTEXITCODE) { throw "Gradle failed" }
}
Invoke-NiagramGradle :Niagram:testDebugUnitTest :Niagram:lintDebug
Invoke-NiagramGradle :Niagram:assembleDebug
Invoke-NiagramGradle :Niagram:installDebug
Invoke-NiagramGradle :Niagram:assembleRelease
~~~

Connect an authorized ARM64 test device before installDebug. A different signing certificate prevents in-place upgrades. Preserve existing app data. Debug uses the Android debug key. Release output under Niagram/build/outputs/apk/release requires separate signing with your own key. Do not commit keys or APKs.

CMake consumes static dependencies under TMessagesProj/jni/prebuild. The Rust script generates libniagram_rust.a. Other vendored binaries are inputs. Full source-to-binary reproducibility has not been established.
