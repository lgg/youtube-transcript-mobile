param(
    [Parameter(Mandatory)]
    [ValidateSet('sdk','verify','prepare','release','publish','clean')]
    [string]$Operation
)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

function Invoke-Checked {
    param([string]$Executable, [string[]]$Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Executable failed (exit $LASTEXITCODE)" }
}

function Get-Sdk {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
    if (-not $sdk -or -not (Test-Path $sdk)) { throw 'Set ANDROID_HOME or ANDROID_SDK_ROOT to the Android SDK.' }
    return $sdk
}

function Confirm-Sdk {
    $sdk = Get-Sdk
    $platform = Join-Path $sdk 'platforms/android-35/android.jar'
    $tools = Join-Path $sdk 'build-tools/35.0.0'
    if (-not (Test-Path $platform) -or -not (Test-Path $tools)) {
        throw 'Install Android SDK platform 35 and build-tools 35.0.0, with licenses accepted.'
    }
    $java = & java -version 2>&1
    if ($LASTEXITCODE -ne 0 -or ($java -join " ") -notmatch 'version "17[."]') { throw 'JDK 17 is required.' }
    if ($env:GITHUB_ENV) { "ANDROID_HOME=$sdk" >> $env:GITHUB_ENV }
}

function Get-Version {
    $properties = ConvertFrom-StringData (Get-Content android/gradle.properties -Raw)
    $version = $properties.appVersion
    $code = $properties.appVersionCode
    if ($version -notmatch '^\d+\.\d+\.\d+$' -or $code -notmatch '^[1-9]\d*$') { throw 'Invalid version in gradle.properties' }
    return @{ Name = $version; Code = $code; Tag = "android-v$version" }
}

function Get-KeyPath {
    return Join-Path $env:RUNNER_TEMP ("youtube-transcript-" + $env:GITHUB_RUN_ID + "-" + $env:GITHUB_RUN_ATTEMPT + ".jks")
}

function Invoke-Gradle {
    param([string[]]$Tasks)
    Push-Location android
    try {
        $gradle = if ($IsWindows) { './gradlew.bat' } else { './gradlew' }
        Invoke-Checked $gradle (@('--no-daemon','--continue') + $Tasks)
    } finally { Pop-Location }
}

function Test-VerifiedSource {
    # GitHub records successful jobs for each run. A release only reuses a
    # successful Verify job from this repository whose checked-out source tree
    # equals the current source, not a branch name or merely a green workflow.
    $tree = & git rev-parse 'HEAD^{tree}'
    if ($LASTEXITCODE -ne 0) { return $false }
    $androidTree = & git rev-parse 'HEAD:android'
    if ($LASTEXITCODE -ne 0) { return $false }
    $json = & gh api "repos/$env:GITHUB_REPOSITORY/actions/workflows/android-release.yml/runs?status=success&per_page=100"
    if ($LASTEXITCODE -ne 0) { return $false }
    try { $runs = ($json | ConvertFrom-Json -ErrorAction Stop).workflow_runs }
    catch {
        Write-Warning 'Verification history unavailable; running complete checks.'
        return $false
    }
    foreach ($run in $runs) {
        if ($run.head_repository.full_name -ne $env:GITHUB_REPOSITORY -or $run.event -notin @('pull_request','workflow_dispatch')) { continue }
        $candidate = & gh api "repos/$env:GITHUB_REPOSITORY/git/commits/$($run.head_sha)" --jq '.tree.sha'
        if ($LASTEXITCODE -ne 0) { continue }
        if ($candidate -ne $tree) {
            # The first verified build predates the runner pause. Only that
            # recorded successful run may cross this policy-only transition;
            # the entire Android build-input subtree must still be identical.
            if ($run.id -ne 48469604555 -or $run.head_sha -ne 'a9979581955de4e4f362d873dfe20711afec925f') { continue }
            $verifiedAndroid = & gh api "repos/$env:GITHUB_REPOSITORY/git/trees/$candidate" --jq '.tree[] | select(.path == "android" and .type == "tree") | .sha'
            if ($LASTEXITCODE -ne 0 -or $verifiedAndroid -ne $androidTree) { continue }
        }
        $jobs = & gh api "repos/$env:GITHUB_REPOSITORY/actions/runs/$($run.id)/attempts/$($run.run_attempt)/jobs?per_page=100" --jq '.jobs[] | select(.name == "Verify" and .conclusion == "success") | select(any(.steps[]; .name == "Unit tests, lint and APK assembly" and .conclusion == "success")) | .id'
        if ($LASTEXITCODE -eq 0 -and $jobs) {
            Write-Host "Reusing verified source tree $tree from run $($run.id)."
            return $true
        }
    }
    return $false
}

switch ($Operation) {
    'sdk' { Confirm-Sdk }
    'verify' { Invoke-Gradle @(':app:testDebugUnitTest',':app:lintDebug',':app:assembleDebug',':app:assembleRelease') }
    'prepare' {
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        if (-not $env:KEYSTORE_B64 -or -not $env:ANDROID_KEYSTORE_PASSWORD -or -not $env:ANDROID_KEY_ALIAS -or -not $env:ANDROID_KEY_PASSWORD) {
            throw 'Configure all four release signing secrets before publishing.'
        }
        $version = Get-Version
        $tags = & gh api "repos/$env:GITHUB_REPOSITORY/releases?per_page=100" --paginate --jq '.[].tag_name'
        if ($LASTEXITCODE -ne 0) { throw 'Could not list releases' }
        if ($version.Tag -in $tags) { throw 'Release already exists; increment version and code.' }
        $key = Get-KeyPath
        if (Test-Path $key) { throw 'Signing file already exists.' }
        $bytes = [Convert]::FromBase64String($env:KEYSTORE_B64)
        $stream = [IO.File]::Open($key, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
        try {
            if (-not $IsWindows) { Invoke-Checked chmod @('600',$key) }
            $stream.Write($bytes, 0, $bytes.Length)
        } finally {
            $stream.Dispose()
            [Array]::Clear($bytes,0,$bytes.Length)
        }
        "ANDROID_KEYSTORE=$key" >> $env:GITHUB_ENV
    }
    'release' {
        if (-not $env:ANDROID_KEYSTORE -or -not (Test-Path $env:ANDROID_KEYSTORE)) { throw 'Signing file missing' }
        if (Test-VerifiedSource) { Invoke-Gradle @(':app:assembleRelease') }
        else {
            Write-Host 'No successful verification for this source tree; running complete checks.'
            Invoke-Gradle @(':app:testDebugUnitTest',':app:lintDebug',':app:assembleRelease')
        }
    }
    'publish' {
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        $version = Get-Version
        $apk = 'android/app/build/outputs/apk/release/app-release.apk'
        $tools = Join-Path (Get-Sdk) 'build-tools/35.0.0'
        $signer = Join-Path $tools $(if ($IsWindows) { 'apksigner.bat' } else { 'apksigner' })
        $aapt = Join-Path $tools $(if ($IsWindows) { 'aapt.exe' } else { 'aapt' })
        Invoke-Checked $signer @('verify','--verbose','--print-certs',$apk)
        $badging = & $aapt dump badging $apk
        if ($LASTEXITCODE -ne 0 -or -not (($badging -join " ") -like "*name='io.github.lgg.youtubetranscript' versionCode='$($version.Code)' versionName='$($version.Name)'*")) {
            throw 'APK identity or version mismatch.'
        }
        New-Item -ItemType Directory -Force dist | Out-Null
        $name = "YouTubeTranscript-Android-$($version.Name).apk"
        Copy-Item $apk "dist/$name"
        $hash = (Get-FileHash "dist/$name" -Algorithm SHA256).Hash.ToLowerInvariant()
        "$hash  $name" | Set-Content -Encoding ascii "dist/$name.sha256"
        $notes = "Android $($version.Name). See CHANGELOG.md."
        Invoke-Checked gh @('release','create',$version.Tag,'--repo',$env:GITHUB_REPOSITORY,'--target',$env:GITHUB_SHA,'--title',"Android $($version.Name)",'--notes',$notes,'--latest',"dist/$name","dist/$name.sha256")
        $published = & gh release view $version.Tag --repo $env:GITHUB_REPOSITORY --json tagName,isDraft,isPrerelease,assets
        if ($LASTEXITCODE -ne 0) { throw 'Could not verify the published release.' }
        $release = $published | ConvertFrom-Json
        if ($release.tagName -ne $version.Tag -or $release.isDraft -or $release.isPrerelease) { throw 'Published release metadata mismatch.' }
        foreach ($asset in @($name,"$name.sha256")) {
            $local = Get-Item "dist/$asset"
            $remote = @($release.assets | Where-Object { $_.name -eq $asset -and $_.state -eq 'uploaded' -and $_.size -eq $local.Length })
            if ($remote.Count -ne 1) { throw "Published asset missing or size mismatch: $asset" }
        }
    }
    'clean' {
        $key = Get-KeyPath
        if (Test-Path $key) { Remove-Item -Force $key }
    }
}
