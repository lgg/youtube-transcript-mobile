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

function Get-ConfiguredPaths {
    param([string[]]$Names)
    foreach ($name in $Names) {
        foreach ($scope in @('Process','User','Machine')) {
            $value = [Environment]::GetEnvironmentVariable($name,$scope)
            if ($value) { [Environment]::ExpandEnvironmentVariables($value.Trim('"')) }
        }
    }
}

function Set-CiEnvironment {
    param([string]$Name,[string]$Value)
    Set-Item -Path "Env:$Name" -Value $Value
    if ($env:GITHUB_ENV) { "$Name=$Value" >> $env:GITHUB_ENV }
}

function Protect-LocalPaths {
    foreach ($name in @('USERPROFILE','USERNAME','COMPUTERNAME','RUNNER_TEMP','RUNNER_TOOL_CACHE','GITHUB_WORKSPACE','JAVA_HOME','ANDROID_HOME','ANDROID_SDK_ROOT','ANDROID_USER_HOME','GRADLE_HOME','GRADLE_USER_HOME','LOCALAPPDATA','APPDATA','TEMP','TMP')) {
        $value = [Environment]::GetEnvironmentVariable($name)
        if ($value -and $value.Length -ge 3) { Write-Output "::add-mask::$value" }
    }
}

function Get-Sdk {
    $paths = @(Get-ConfiguredPaths @('ANDROID_HOME','ANDROID_SDK_ROOT'))
    if ($env:LOCALAPPDATA) { $paths += (Join-Path $env:LOCALAPPDATA 'Android/Sdk') }
    $paths += @('C:/Android/Sdk','D:/Android/Sdk')
    $required = @('platforms/android-36/android.jar','build-tools/36.0.0/aapt.exe','build-tools/36.0.0/apksigner.bat','build-tools/36.0.0/zipalign.exe','licenses/android-sdk-license')
    foreach ($path in ($paths | Select-Object -Unique)) {
        if (-not (Test-Path -LiteralPath $path -PathType Container)) { continue }
        $absent = @($required | Where-Object { -not (Test-Path -LiteralPath (Join-Path $path $_) -PathType Leaf) })
        if ($absent.Count -eq 0) { return $path }
    }
    throw 'Existing Android SDK with platform 36, Build Tools 36.0.0 and accepted licenses not found; no installation attempted.'
}

function Get-ExistingJdk {
    $paths = @(Get-ConfiguredPaths @('JAVA_HOME','JDK_HOME'))
    $command = Get-Command java.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { $paths += (Split-Path (Split-Path $command.Source -Parent) -Parent) }
    if ($env:ProgramFiles) {
        $paths += (Join-Path $env:ProgramFiles 'Android/Android Studio/jbr')
        foreach ($directory in @('Java','Eclipse Adoptium','Microsoft','Amazon Corretto','BellSoft','Zulu')) {
            $root = Join-Path $env:ProgramFiles $directory
            if (Test-Path $root) { $paths += @(Get-ChildItem -LiteralPath $root -Directory -ErrorAction SilentlyContinue | Select-Object -ExpandProperty FullName) }
        }
    }
    if ($env:LOCALAPPDATA) { $paths += (Join-Path $env:LOCALAPPDATA 'Programs/Android Studio/jbr') }
    foreach ($path in ($paths | Select-Object -Unique)) {
        $java = Join-Path $path 'bin/java.exe'
        if (-not (Test-Path $java -PathType Leaf) -or -not (Test-Path (Join-Path $path 'bin/javac.exe') -PathType Leaf)) { continue }
        $raw = (& $java -version 2>&1 | Out-String)
        if ($LASTEXITCODE -ne 0) { continue }
        $version = [regex]::Match($raw,'version "(\d+)(?:\.|")')
        if ($version.Success -and [int]$version.Groups[1].Value -ge 17 -and [int]$version.Groups[1].Value -le 26) {
            return @{ Path=$path; Major=[int]$version.Groups[1].Value }
        }
    }
    throw 'No existing Gradle-compatible JDK 17–26 found (including Android Studio JBR). No installation attempted.'
}

function Get-ExistingGradle {
    $wrapper = Get-Content android/gradle/wrapper/gradle-wrapper.properties -Raw
    if ($wrapper -notmatch 'gradle-([0-9.]+)-(?:bin|all)\.zip') { throw 'Invalid Gradle wrapper version.' }
    $requiredVersion = $Matches[1]
    $homes = @(Get-ConfiguredPaths @('GRADLE_HOME'))
    $homes += @("C:/Gradle/gradle-$requiredVersion","D:/Gradle/gradle-$requiredVersion")
    $command = Get-Command gradle.bat -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { $homes += (Split-Path (Split-Path $command.Source -Parent) -Parent) }
    $caches = @(Get-ConfiguredPaths @('GRADLE_USER_HOME'))
    if ($env:USERPROFILE) { $caches += (Join-Path $env:USERPROFILE '.gradle') }
    foreach ($cache in ($caches | Select-Object -Unique)) {
        foreach ($kind in @('bin','all')) {
            $root = Join-Path $cache "wrapper/dists/gradle-$requiredVersion-$kind"
            if (Test-Path $root) {
                $homes += @(Get-ChildItem -LiteralPath $root -Directory | ForEach-Object { Join-Path $_.FullName "gradle-$requiredVersion" })
            }
        }
    }
    foreach ($home in ($homes | Select-Object -Unique)) {
        $candidate = Join-Path $home 'bin/gradle.bat'
        if ((Test-Path -LiteralPath $candidate -PathType Leaf) -and (Test-Path (Join-Path $home "lib/gradle-launcher-$requiredVersion.jar"))) {
            return $candidate
        }
    }
    throw "Gradle $requiredVersion is not installed or cached; no download attempted."
}

function Confirm-Sdk {
    if (-not $IsWindows) { throw 'This workflow requires the designated Windows runner.' }
    Protect-LocalPaths
    $missing = [System.Collections.Generic.List[string]]::new()
    try { $sdk = Get-Sdk } catch { $missing.Add($_.Exception.Message) }
    try { $jdk = Get-ExistingJdk } catch { $missing.Add($_.Exception.Message) }
    try { $gradle = Get-ExistingGradle } catch { $missing.Add($_.Exception.Message) }
    if (-not (Get-Command git.exe -CommandType Application -ErrorAction SilentlyContinue)) { $missing.Add('Git unavailable on PATH.') }
    if ($missing.Count) { throw ("Existing Windows environment is incomplete; nothing was installed:" + [Environment]::NewLine + ($missing -join [Environment]::NewLine)) }
    Set-CiEnvironment JAVA_HOME $jdk.Path
    Set-CiEnvironment ANDROID_HOME $sdk
    Set-CiEnvironment ANDROID_SDK_ROOT $sdk
    Set-CiEnvironment GRADLE_HOME (Split-Path (Split-Path $gradle -Parent) -Parent)
    if (-not $env:GRADLE_USER_HOME -and $env:USERPROFILE) { Set-CiEnvironment GRADLE_USER_HOME (Join-Path $env:USERPROFILE '.gradle') }
    Protect-LocalPaths
    Write-Host "Existing JDK major: $($jdk.Major)"
    Write-Host 'Existing Android SDK platform 36 and Build Tools 36.0.0 found.'
    Write-Host "Existing Gradle: $(Split-Path $env:GRADLE_HOME -Leaf)"
    Write-Host "PowerShell: $($PSVersionTable.PSVersion)"
    Write-Host "GitHub CLI available: $([bool](Get-Command gh.exe -CommandType Application -ErrorAction SilentlyContinue))"
    Invoke-Checked $gradle @('--offline','--version')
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
    $gradle = Get-ExistingGradle
    Protect-LocalPaths
    $arguments = @('--no-daemon','--continue','--console=plain','--no-scan','-Pandroid.builder.sdkDownload=false','-Porg.gradle.java.installations.auto-download=false')
    if ($env:ANDROID_DEPENDENCY_DOWNLOADS_ALLOWED -ne 'true') { $arguments += '--offline' }
    else { Write-Host 'Owner explicitly allowed project Maven dependency resolution. No system SDK/JDK/Gradle installation.' }
    Push-Location android
    try {
        Invoke-Checked $gradle ($arguments + $Tasks)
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
        if (-not (Get-Command gh.exe -CommandType Application -ErrorAction SilentlyContinue)) {
            throw 'GitHub CLI gh.exe is required for release. No installation attempted.'
        }
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        $version = Get-Version
        $count = @(@($env:KEYSTORE_B64,$env:ANDROID_KEYSTORE_PASSWORD,$env:ANDROID_KEY_ALIAS,$env:ANDROID_KEY_PASSWORD) | Where-Object { $_ }).Count
        if ($count -eq 0 -and $env:ANDROID_ALLOW_DEVICE_PREVIEW -eq 'true') {
            # A preview has its own application ID and cannot replace a production-signed app.
            Set-CiEnvironment ANDROID_DEVICE_PREVIEW 'true'
            $version.Tag += '-preview'
        } elseif ($count -ne 4) {
            throw 'Configure all four production signing secrets; partial credentials are never ignored.'
        }
        $tags = & gh api "repos/$env:GITHUB_REPOSITORY/releases?per_page=100" --paginate --jq '.[].tag_name'
        if ($LASTEXITCODE -ne 0) { throw 'Could not list releases' }
        if ($version.Tag -in $tags) { throw 'Release already exists; increment version and code.' }
        if ($env:ANDROID_DEVICE_PREVIEW -eq 'true') {
            Write-Host 'Publishing an explicitly authorized test preview, not a production release.'
            break
        }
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
        $preview = $env:ANDROID_DEVICE_PREVIEW -eq 'true'
        if (-not $preview -and (-not $env:ANDROID_KEYSTORE -or -not (Test-Path $env:ANDROID_KEYSTORE))) { throw 'Signing file missing' }
        if ($preview) { $task = ':app:assembleDebug' } else { $task = ':app:assembleRelease' }
        if (Test-VerifiedSource) { Invoke-Gradle @($task) }
        else {
            if ($env:GITHUB_EVENT_NAME -eq 'pull_request') { throw 'Automatic publication requires successful verification of the exact source tree.' }
            Write-Host 'No successful verification for this source tree; running complete checks.'
            Invoke-Gradle @(':app:testDebugUnitTest',':app:lintDebug',$task)
        }
    }
    'publish' {
        if ($env:GITHUB_REF -ne 'refs/heads/master') { throw 'Stable releases must use master.' }
        $version = Get-Version
        $preview = $env:ANDROID_DEVICE_PREVIEW -eq 'true'
        $package = 'io.github.lgg.youtubetranscript'
        $apk = 'android/app/build/outputs/apk/release/app-release.apk'
        if ($preview) {
            $package += '.preview'
            $version.Name += '-preview'
            $version.Tag += '-preview'
            $apk = 'android/app/build/outputs/apk/debug/app-debug.apk'
        }
        $tools = Join-Path (Get-Sdk) 'build-tools/36.0.0'
        $signer = Join-Path $tools $(if ($IsWindows) { 'apksigner.bat' } else { 'apksigner' })
        $aapt = Join-Path $tools $(if ($IsWindows) { 'aapt.exe' } else { 'aapt' })
        Invoke-Checked $signer @('verify','--verbose','--print-certs',$apk)
        $badging = & $aapt dump badging $apk
        if ($LASTEXITCODE -ne 0 -or -not (($badging -join " ") -like "*name='$package' versionCode='$($version.Code)' versionName='$($version.Name)'*")) {
            throw 'APK identity or version mismatch.'
        }
        New-Item -ItemType Directory -Force dist | Out-Null
        $name = "YouTubeTranscript-Android-$($version.Name).apk"
        Copy-Item $apk "dist/$name"
        $hash = (Get-FileHash "dist/$name" -Algorithm SHA256).Hash.ToLowerInvariant()
        "$hash  $name" | Set-Content -Encoding ascii "dist/$name.sha256"
        $notes = "Android $($version.Name). See CHANGELOG.md."
        $releaseFlag = '--latest'
        if ($preview) {
            $notes = 'Device testing preview. Separate application ID and debug signature; installs alongside a future production release. Enable prereleases in Obtainium. See CHANGELOG.md.'
            $releaseFlag = '--prerelease'
        }
        $source = (& git rev-parse HEAD).Trim()
        if ($LASTEXITCODE -ne 0 -or $source -notmatch '^[0-9a-f]{40}
        $published = & gh release view $version.Tag --repo $env:GITHUB_REPOSITORY --json tagName,isDraft,isPrerelease,assets
        if ($LASTEXITCODE -ne 0) { throw 'Could not verify the published release.' }
        $release = $published | ConvertFrom-Json
        if ($release.tagName -ne $version.Tag -or $release.isDraft -or ([bool]$release.isPrerelease -ne $preview)) { throw 'Published release metadata mismatch.' }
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
) { throw 'Cannot identify release source.' }
        Invoke-Checked gh @('release','create',$version.Tag,'--repo',$env:GITHUB_REPOSITORY,'--target',$source,'--title',"Android $($version.Name)",'--notes',$notes,$releaseFlag,"dist/$name","dist/$name.sha256")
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
