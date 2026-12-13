param([switch]$DebugOnly, [switch]$Preflight)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
$sdkmanager = Join-Path $env:ANDROID_HOME 'cmdline-tools/latest/bin/sdkmanager.bat'
& $sdkmanager 'platforms;android-36' 'build-tools;36.0.0'
if ($LASTEXITCODE) { throw 'Android SDK setup failed' }
Push-Location android
try {
    if ($Preflight) { $tasks = @('--version') }
    elseif ($DebugOnly) { $tasks = @(':app:assembleDebug') }
    else { $tasks = @(':app:testDebugUnitTest', ':app:lintDebug', ':app:assembleRelease') }
    & .\gradlew.bat --no-daemon --continue --console=plain --no-scan '-Pandroid.builder.sdkDownload=false' '-Porg.gradle.java.installations.auto-download=false' @tasks
    if ($LASTEXITCODE) { throw 'Gradle failed' }
} finally { Pop-Location }
if (-not $Preflight -and -not $DebugOnly) {
    $apk = 'android/app/build/outputs/apk/release/app-release-unsigned.apk'
    if (-not (Test-Path $apk)) { throw 'Unsigned release APK missing' }
    $aapt = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0/aapt.exe'
    python scripts/verify-mobile-metadata.py android $apk --aapt $aapt
    if ($LASTEXITCODE) { throw 'Compiled APK metadata verification failed' }
    $hash = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  app-release-unsigned.apk" | Set-Content -Encoding ascii "$apk.sha256"
}
