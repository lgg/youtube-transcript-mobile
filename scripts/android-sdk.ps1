# Establish a per-job Android SDK environment on the dedicated Windows runner.
$ErrorActionPreference = 'Stop'
$candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA 'Android/Sdk') }
if ($env:RUNNER_TOOL_CACHE) { $candidates += (Join-Path $env:RUNNER_TOOL_CACHE 'android-sdk') }
$sdk = $null
foreach ($candidate in $candidates) {
    if ($candidate -and (Test-Path (Join-Path $candidate 'cmdline-tools/latest/bin/sdkmanager.bat'))) {
        $sdk = $candidate
        break
    }
}
if (-not $sdk) {
    if (-not $env:RUNNER_TOOL_CACHE) { throw 'Android SDK not found; configure ANDROID_HOME or RUNNER_TOOL_CACHE.' }
    $sdk = Join-Path $env:RUNNER_TOOL_CACHE 'android-sdk'
    $tools = Join-Path $sdk 'cmdline-tools/latest'
    $stage = Join-Path $env:RUNNER_TEMP ("android-sdk-" + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Force $stage | Out-Null
    try {
        $archive = Join-Path $stage 'tools.zip'
        Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip' -OutFile $archive
        Expand-Archive -LiteralPath $archive -DestinationPath $stage
        if (-not (Test-Path (Join-Path $stage 'cmdline-tools/bin/sdkmanager.bat'))) { throw 'Invalid Android command-line tools archive.' }
        New-Item -ItemType Directory -Force $tools | Out-Null
        Copy-Item (Join-Path $stage 'cmdline-tools/*') $tools -Recurse -Force
    } finally { Remove-Item $stage -Recurse -Force }
}
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
if ($env:GITHUB_ENV) {
    "ANDROID_HOME=$sdk" >> $env:GITHUB_ENV
    "ANDROID_SDK_ROOT=$sdk" >> $env:GITHUB_ENV
}
$sdkmanager = Join-Path $sdk 'cmdline-tools/latest/bin/sdkmanager.bat'
if (-not (Test-Path (Join-Path $sdk 'platforms/android-36/android.jar')) -or
    -not (Test-Path (Join-Path $sdk 'build-tools/36.0.0/apksigner.bat')) -or
    -not (Test-Path (Join-Path $sdk 'build-tools/36.0.0/aapt.exe'))) {
    1..100 | ForEach-Object { 'y' } | & $sdkmanager "--sdk_root=$sdk" --licenses
    if ($LASTEXITCODE -ne 0) { throw 'Android SDK license setup failed' }
    & $sdkmanager "--sdk_root=$sdk" 'platforms;android-36' 'build-tools;36.0.0'
    if ($LASTEXITCODE -ne 0) { throw 'Android SDK setup failed' }
}
Write-Output "Android SDK ready: $sdk"
