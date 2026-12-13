param(
    [Parameter(Mandatory)]
    [ValidateSet('prepare','release','publish','clean')]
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
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { throw 'ANDROID_HOME missing' }
    foreach ($tool in @('aapt.exe','apksigner.bat','zipalign.exe')) {
        if (-not (Test-Path (Join-Path $sdk "build-tools/36.0.0/$tool"))) { throw "Missing signing tool: $tool" }
    }
    return $sdk
}

function Get-Version {
    $properties = ConvertFrom-StringData (Get-Content android/gradle.properties -Raw)
    $version = $properties.appVersion
    $code = $properties.appVersionCode
    if ($version -notmatch '^\d+\.\d+\.\d+$' -or $code -notmatch '^[1-9]\d*$') { throw 'Invalid version in gradle.properties' }
    return @{ Name = $version; Code = $code; Tag = "android-v$version" }
}

function Get-KeyPath {
    return Join-Path $env:RUNNER_TEMP ("youtube-transcript-" + $env:GITHUB_RUN_ID + "-" + $env:GITHUB_RUN_ATTEMPT + ".p12")
}

switch ($Operation) {
    'prepare' {
        if (-not (Get-Command gh.exe -CommandType Application -ErrorAction SilentlyContinue)) {
            throw 'GitHub CLI gh.exe is required for release. No installation attempted.'
        }
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        $version = Get-Version
        if ([version]$version.Name -lt [version]'1.5.0') { throw 'New signing identity starts at Android 1.5.0.' }
        if (-not $env:ANDROID_RELEASE_KEYSTORE_B64 -or -not $env:ANDROID_RELEASE_KEYSTORE_PASSWORD -or
            $env:ANDROID_SIGNING_CERT_SHA256 -notmatch '^[0-9a-f]{64}$') {
            throw 'Initialize the new permanent release key once using scripts/setup-android-signing.ps1. No legacy key is required.'
        }
        $tags = & gh api "repos/$env:GITHUB_REPOSITORY/releases?per_page=100" --paginate --jq '.[].tag_name'
        if ($LASTEXITCODE -ne 0) { throw 'Could not list releases' }
        if ($version.Tag -in $tags) { throw 'Release already exists; increment version and code.' }
        $key = Get-KeyPath
        Write-Output "::add-mask::$key"
        if (Test-Path $key) { throw 'Signing file already exists.' }
        $bytes = [Convert]::FromBase64String($env:ANDROID_RELEASE_KEYSTORE_B64)
        $stream = [IO.File]::Open($key, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
        try {
            if (-not $IsWindows) { Invoke-Checked chmod @('600',$key) }
            $stream.Write($bytes, 0, $bytes.Length)
        } finally {
            $stream.Dispose()
            [Array]::Clear($bytes,0,$bytes.Length)
        }
        $certificate = Join-Path $env:RUNNER_TEMP 'android-release-cert.der'
        try {
            Invoke-Checked keytool @('-exportcert','-storetype','PKCS12','-keystore',$key,'-alias','release','-storepass:env','ANDROID_RELEASE_KEYSTORE_PASSWORD','-file',$certificate)
            $actual = (Get-FileHash $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actual -ne $env:ANDROID_SIGNING_CERT_SHA256.ToLowerInvariant()) { throw 'Configured signing certificate does not match the permanent release certificate.' }
        } finally {
            if (Test-Path $certificate) { Remove-Item -Force $certificate }
        }
        "ANDROID_KEYSTORE=$key" >> $env:GITHUB_ENV
    }
    'release' {
        if (-not $env:ANDROID_KEYSTORE -or -not (Test-Path $env:ANDROID_KEYSTORE)) { throw 'Signing file missing' }
        $apk = 'android/app/build/outputs/apk/release/app-release.apk'
        $unsigned = 'android/app/build/outputs/apk/release/app-release-unsigned.apk'
        if (-not (Test-Path $unsigned)) { throw 'Verified unsigned APK missing; run verification first.' }
        $tools = Join-Path (Get-Sdk) 'build-tools/36.0.0'
        $aligned = Join-Path $env:RUNNER_TEMP 'release-aligned.apk'
        Invoke-Checked (Join-Path $tools 'zipalign.exe') @('-f','-P','16','4',$unsigned,$aligned)
        Invoke-Checked (Join-Path $tools 'apksigner.bat') @('sign','--ks',$env:ANDROID_KEYSTORE,'--ks-type','PKCS12','--ks-key-alias','release','--ks-pass','env:ANDROID_RELEASE_KEYSTORE_PASSWORD','--key-pass','env:ANDROID_RELEASE_KEYSTORE_PASSWORD','--out',$apk,$aligned)

    }
    'publish' {
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Releases must use master.' }
        $version = Get-Version
        $package = 'io.github.lgg.youtubetranscript.preview'
        $apk = 'android/app/build/outputs/apk/release/app-release.apk'
        $tools = Join-Path (Get-Sdk) 'build-tools/36.0.0'
        $signer = Join-Path $tools 'apksigner.bat'
        $aapt = Join-Path $tools 'aapt.exe'
        $signature = & $signer verify --verbose --print-certs $apk
        if ($LASTEXITCODE -ne 0) { throw 'APK signature invalid.' }
        $signature | Write-Host
        $expected = $env:ANDROID_SIGNING_CERT_SHA256
        if ($expected -notmatch '^[0-9a-f]{64}$' -or ($signature -join " ") -notmatch ("(?i)Signer #1 certificate SHA-256 digest:\s*" + $expected)) { throw 'APK signing certificate differs from the configured permanent release key.' }
        # The first release in the new signing era establishes the public continuity anchor.
        if ([version]$version.Name -gt [version]'1.5.0') {
            $anchor = Join-Path $env:RUNNER_TEMP 'android-signing-anchor'
            New-Item -ItemType Directory -Force $anchor | Out-Null
            try {
                Invoke-Checked gh @('release','download','android-v1.5.0','--repo',$env:GITHUB_REPOSITORY,'--pattern','YouTubeTranscript-Android-1.5.0.apk','--dir',$anchor,'--clobber')
                $oldSignature = & $signer verify --print-certs (Join-Path $anchor 'YouTubeTranscript-Android-1.5.0.apk')
                if ($LASTEXITCODE -ne 0 -or ($oldSignature -join " ") -notmatch ("(?i)Signer #1 certificate SHA-256 digest:\s*" + $expected)) {
                    throw 'Signing identity differs from the Android 1.5.0 continuity anchor.'
                }
            } finally { Remove-Item -Recurse -Force $anchor }
        }
        $badging = & $aapt dump badging $apk
        if ($LASTEXITCODE -ne 0 -or -not (($badging -join " ") -like "*name='$package' versionCode='$($version.Code)' versionName='$($version.Name)'*")) {
            throw 'APK identity or version mismatch.'
        }
        if (($badging -join " ") -match 'application-debuggable') { throw 'Refusing to publish a debuggable APK.' }
        New-Item -ItemType Directory -Force dist | Out-Null
        $name = "YouTubeTranscript-Android-$($version.Name).apk"
        Copy-Item $apk "dist/$name" -Force
        $hash = (Get-FileHash "dist/$name" -Algorithm SHA256).Hash.ToLowerInvariant()
        "$hash  $name" | Set-Content -Encoding ascii "dist/$name.sha256"
        $notes = "Android $($version.Name). Non-debuggable release build. Uses the permanent release signing key introduced in 1.5.0. Upgrading from 1.4.3 or earlier requires one uninstall/reinstall; later releases support in-place upgrades. See CHANGELOG.md."
        $releaseFlag = '--latest'
        $source = (& git rev-parse HEAD).Trim()
        if ($LASTEXITCODE -ne 0 -or $source -notmatch '^[0-9a-f]{40}$') { throw 'Cannot identify release source.' }
        Invoke-Checked gh @('release','create',$version.Tag,'--repo',$env:GITHUB_REPOSITORY,'--target',$source,'--title',"Android $($version.Name)",'--notes',$notes,$releaseFlag,"dist/$name","dist/$name.sha256")
        $published = & gh api "repos/$env:GITHUB_REPOSITORY/releases/tags/$($version.Tag)"
        if ($LASTEXITCODE -ne 0) { throw 'Could not verify the published release.' }
        $release = $published | ConvertFrom-Json
        if ($release.tag_name -ne $version.Tag -or $release.draft -or $release.prerelease) { throw 'Published release metadata mismatch.' }
        foreach ($asset in @($name,"$name.sha256")) {
            $local = Get-Item "dist/$asset"
            $remote = @($release.assets | Where-Object { $_.name -eq $asset -and $_.state -eq 'uploaded' -and $_.size -eq $local.Length })
            if ($remote.Count -ne 1) { throw "Published asset missing or size mismatch: $asset" }
        }
    }
    'clean' {
        $key = Get-KeyPath
        if (Test-Path $key) { Remove-Item -Force $key }
        $aligned = Join-Path $env:RUNNER_TEMP 'release-aligned.apk'
        if (Test-Path $aligned) { Remove-Item -Force $aligned }
    }
}
