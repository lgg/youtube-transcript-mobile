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

function Get-ExpectedFingerprint {
    $expected = $env:ANDROID_SIGNING_CERT_SHA256
    if ([string]::IsNullOrWhiteSpace($expected) -or $expected -notmatch '^[0-9a-fA-F]{64}
    'prepare' {
        if (-not (Get-Command gh.exe -CommandType Application -ErrorAction SilentlyContinue)) {
            throw 'GitHub CLI gh.exe is required for release. No installation attempted.'
        }
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        $version = Get-Version
        $tags = & gh api "repos/$env:GITHUB_REPOSITORY/releases?per_page=100" --paginate --jq '.[].tag_name'
        if ($LASTEXITCODE -ne 0) { throw 'Could not list releases' }
        if ($version.Tag -in $tags) { throw 'Release already exists; increment version and code.' }
        $expected = Get-ExpectedFingerprint
        if ([string]::IsNullOrWhiteSpace($env:ANDROID_RELEASE_KEYSTORE_BASE64) -or
            [string]::IsNullOrWhiteSpace($env:ANDROID_RELEASE_KEYSTORE_PASSWORD)) {
            throw 'Permanent Android signing secrets are missing. Refusing to generate a replacement key.'
        }
        $key = Get-KeyPath
        if (Test-Path $key) { throw 'Signing file already exists.' }
        $certificate = "$key.der"
        try {
            $material = [Convert]::FromBase64String($env:ANDROID_RELEASE_KEYSTORE_BASE64.Trim())
            try { [IO.File]::WriteAllBytes($key,$material) }
            finally { [Array]::Clear($material,0,$material.Length) }
            Invoke-Checked keytool @('-exportcert','-storetype','PKCS12','-keystore',$key,'-alias','release','-storepass:env','ANDROID_RELEASE_KEYSTORE_PASSWORD','-file',$certificate)
            $actual = (Get-FileHash $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actual -ne $expected) { throw 'Signing certificate differs from the pinned permanent identity. Publication blocked.' }
            Write-Output "Permanent signing certificate verified: $actual"
        } catch {
            if (Test-Path $key) { Remove-Item -Force $key }
            throw
        } finally {
            if (Test-Path $certificate) { Remove-Item -Force $certificate }
        }
    }
    'release' {
        $key = Get-KeyPath
        if (-not (Test-Path $key) -or [string]::IsNullOrWhiteSpace($env:ANDROID_RELEASE_KEYSTORE_PASSWORD)) { throw 'Permanent signing material missing' }
        $apk = 'android/app/build/outputs/apk/release/app-release.apk'
        $unsigned = 'android/app/build/outputs/apk/release/app-release-unsigned.apk'
        if (-not (Test-Path $unsigned)) { throw 'Verified unsigned APK missing; run verification first.' }
        $tools = Join-Path (Get-Sdk) 'build-tools/36.0.0'
        $aligned = Join-Path $env:RUNNER_TEMP 'release-aligned.apk'
        Invoke-Checked (Join-Path $tools 'zipalign.exe') @('-f','-P','16','4',$unsigned,$aligned)
        Invoke-Checked (Join-Path $tools 'apksigner.bat') @('sign','--ks',$key,'--ks-type','PKCS12','--ks-key-alias','release','--ks-pass','env:ANDROID_RELEASE_KEYSTORE_PASSWORD','--key-pass','env:ANDROID_RELEASE_KEYSTORE_PASSWORD','--out',$apk,$aligned)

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
        $expected = Get-ExpectedFingerprint
        if (($signature -join " ") -notmatch ("(?i)Signer #1 certificate SHA-256 digest:\s*" + $expected)) { throw 'APK signing certificate differs from the pinned permanent identity.' }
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
        $notes = "Android $($version.Name). Non-debuggable release build. Signed with the permanent release certificate. Installations signed with the old disposable certificates need a one-time migration; export important local data before uninstalling. Later releases using this certificate support in-place updates. See CHANGELOG.md."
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
        $certificate = "$key.der"
        if (Test-Path $certificate) { Remove-Item -Force $certificate }
    }
}
) {
        throw 'Missing or invalid pinned Android signing certificate SHA-256.'
    }
    return $expected.ToLowerInvariant()
}

switch ($Operation) {
    'prepare' {
        if (-not (Get-Command gh.exe -CommandType Application -ErrorAction SilentlyContinue)) {
            throw 'GitHub CLI gh.exe is required for release. No installation attempted.'
        }
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        $version = Get-Version
        $tags = & gh api "repos/$env:GITHUB_REPOSITORY/releases?per_page=100" --paginate --jq '.[].tag_name'
        if ($LASTEXITCODE -ne 0) { throw 'Could not list releases' }
        if ($version.Tag -in $tags) { throw 'Release already exists; increment version and code.' }
        $expected = Get-ExpectedFingerprint
        if ([string]::IsNullOrWhiteSpace($env:ANDROID_RELEASE_KEYSTORE_BASE64) -or
            [string]::IsNullOrWhiteSpace($env:ANDROID_RELEASE_KEYSTORE_PASSWORD)) {
            throw 'Permanent Android signing secrets are missing. Refusing to generate a replacement key.'
        }
        $key = Get-KeyPath
        if (Test-Path $key) { throw 'Signing file already exists.' }
        $certificate = "$key.der"
        try {
            $material = [Convert]::FromBase64String($env:ANDROID_RELEASE_KEYSTORE_BASE64.Trim())
            try { [IO.File]::WriteAllBytes($key,$material) }
            finally { [Array]::Clear($material,0,$material.Length) }
            Invoke-Checked keytool @('-exportcert','-storetype','PKCS12','-keystore',$key,'-alias','release','-storepass:env','ANDROID_RELEASE_KEYSTORE_PASSWORD','-file',$certificate)
            $actual = (Get-FileHash $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actual -ne $expected) { throw 'Signing certificate differs from the pinned permanent identity. Publication blocked.' }
            Write-Output "Permanent signing certificate verified: $actual"
        } catch {
            if (Test-Path $key) { Remove-Item -Force $key }
            throw
        } finally {
            if (Test-Path $certificate) { Remove-Item -Force $certificate }
        }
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
        if ($expected -notmatch '^[0-9a-f]{64}$' -or ($signature -join " ") -notmatch ("(?i)Signer #1 certificate SHA-256 digest:\s*" + $expected)) { throw 'APK signing certificate differs from the key generated for this publication.' }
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
        $notes = "Android $($version.Name). Non-debuggable release build. Automatically signed for direct sideloading with a disposable key. Existing installations with a different signature must be uninstalled first; uninstalling removes local app data. Future releases may require reinstalling too. See CHANGELOG.md."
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
        'ANDROID_RELEASE_KEYSTORE_PASSWORD=' >> $env:GITHUB_ENV
    }
}
