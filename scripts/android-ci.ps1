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
    foreach ($gradleDirectory in ($homes | Select-Object -Unique)) {
        $candidate = Join-Path $gradleDirectory 'bin/gradle.bat'
        if ((Test-Path -LiteralPath $candidate -PathType Leaf) -and (Test-Path (Join-Path $gradleDirectory "lib/gradle-launcher-$requiredVersion.jar"))) {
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
    $tree = & git rev-parse 'HEAD^{tree}'
    if ($LASTEXITCODE -ne 0) { return $false }
    $json = & gh api "repos/$env:GITHUB_REPOSITORY/actions/workflows/android-release.yml/runs?status=success&per_page=100"
    if ($LASTEXITCODE -ne 0) { return $false }
    try { $runs = ($json | ConvertFrom-Json -ErrorAction Stop).workflow_runs }
    catch { return $false }
    foreach ($run in $runs) {
        if ($run.head_repository.full_name -ne $env:GITHUB_REPOSITORY -or $run.event -notin @('pull_request','workflow_dispatch')) { continue }
        $candidate = & gh api "repos/$env:GITHUB_REPOSITORY/git/commits/$($run.head_sha)" --jq '.tree.sha'
        if ($LASTEXITCODE -ne 0 -or $candidate -ne $tree) { continue }
        $jobs = & gh api "repos/$env:GITHUB_REPOSITORY/actions/runs/$($run.id)/attempts/$($run.run_attempt)/jobs?per_page=100" --jq '.jobs[] | select(.name == "Verify" and .conclusion == "success") | select(any(.steps[]; .name == "Unit tests, lint and APK assembly" and .conclusion == "success")) | .id'
        if ($LASTEXITCODE -eq 0 -and $jobs) {
            Write-Host "Reusing verified source tree $tree from run $($run.id)."
            return $true
        }
    }
    return $false
}

# The first installed APK used this existing local certificate. The private key
# is never exported, generated or uploaded by this pipeline.
function Get-ExistingUpdateKey {
    $candidates = @()
    if ($env:ANDROID_USER_HOME) { $candidates += (Join-Path $env:ANDROID_USER_HOME 'debug.keystore') }
    if ($env:USERPROFILE) { $candidates += (Join-Path $env:USERPROFILE '.android/debug.keystore') }
    if ($env:ANDROID_SDK_HOME) { $candidates += (Join-Path $env:ANDROID_SDK_HOME '.android/debug.keystore') }
    $keytool = Join-Path $env:JAVA_HOME 'bin/keytool.exe'
    $expected = '1c4df3c77a263156defcb09a283f1febab00349520b347d54b67fcbf9aa7442c'
    foreach ($key in ($candidates | Select-Object -Unique)) {
        if (-not (Test-Path -LiteralPath $key -PathType Leaf)) { continue }
        $info = & $keytool '-J-Duser.language=en' '-J-Duser.country=US' -list -v -keystore $key -storepass android -alias androiddebugkey 2>&1 | Out-String
        if ($LASTEXITCODE -ne 0) { continue }
        $match = [regex]::Match($info,'(?im)^\s*SHA256:\s*([0-9A-F:]+)')
        if ($match.Success -and ($match.Groups[1].Value.Replace(':','').ToLowerInvariant() -eq $expected)) { return $key }
    }
    throw 'The previously used signing certificate was not found on the runner. No new key was generated; do not install an incompatible update.'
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
        if ($count -ne 0 -and $count -ne 4) {
            throw 'Partial signing configuration is not supported.'
        }
        $tags = & gh api "repos/$env:GITHUB_REPOSITORY/releases?per_page=100" --paginate --jq '.[].tag_name'
        if ($LASTEXITCODE -ne 0) { throw 'Could not list releases' }
        if ($version.Tag -in $tags) { throw 'Release already exists; increment version and code.' }
        if ($count -eq 0) {
            $existingKey = Get-ExistingUpdateKey
            Write-Output "::add-mask::$existingKey"
            Set-CiEnvironment ANDROID_EXISTING_SIGNER 'true'
            Set-CiEnvironment ANDROID_KEYSTORE $existingKey
            Write-Host 'Using the existing local signing certificate for an in-place, non-debuggable update.'
            break
        }
        $key = Get-KeyPath
        Write-Output "::add-mask::$key"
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
        $task = ':app:assembleRelease'
        if (Test-VerifiedSource) { Invoke-Gradle @($task) }
        else {
            if ($env:GITHUB_EVENT_NAME -eq 'pull_request') { throw 'Automatic publication requires successful verification of the exact source tree.' }
            Write-Host 'No successful verification for this source tree; running complete checks.'
            Invoke-Gradle @(':app:testDebugUnitTest',':app:lintDebug',$task)
        }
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
        $expected = '1c4df3c77a263156defcb09a283f1febab00349520b347d54b67fcbf9aa7442c'
        if (($signature -join " ") -notmatch ("(?i)Signer #1 certificate SHA-256 digest:\s*" + $expected)) { throw 'APK signing certificate differs from the installed version.' }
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
        $notes = "Android $($version.Name). Non-debuggable release build. Existing installation ID and signing certificate retained for in-place upgrades. See CHANGELOG.md."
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
    }
}
