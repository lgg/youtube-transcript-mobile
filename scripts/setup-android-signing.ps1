# One-time owner setup. Not a runner and not part of application CI.
# Creates a new permanent key only; never reads an old debug/release keystore.
[CmdletBinding()]
param([switch]$NoPublish)
$ErrorActionPreference = 'Stop'
$repo = 'lgg/youtube-transcript-mobile'
$secretKey = 'ANDROID_RELEASE_KEYSTORE_B64'
$secretPassword = 'ANDROID_RELEASE_KEYSTORE_PASSWORD'
$variable = 'ANDROID_SIGNING_CERT_SHA256'
function Invoke-Gh {
    & gh @args
    if ($LASTEXITCODE -ne 0) { throw 'GitHub CLI command failed. No existing signing key has been replaced.' }
}
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    throw 'Install GitHub CLI (winget install --id GitHub.cli -e), then reopen PowerShell.'
}
& gh auth status --hostname github.com *> $null
if ($LASTEXITCODE -ne 0) { Invoke-Gh auth login --hostname github.com --web --git-protocol https }
$login = (Invoke-Gh api user --jq '.login').Trim()
if ($login -ne 'lgg') { throw 'Use the GitHub account lgg to initialize signing.' }

$names = @(Invoke-Gh secret list --repo $repo --json name --jq '.[].name')
$variables = @(Invoke-Gh variable list --repo $repo --json name --jq '.[].name')
$hasCert = $variable -in $variables
$hasKey = $secretKey -in $names
$hasPassword = $secretPassword -in $names

if (-not ($hasCert -and $hasKey -and $hasPassword)) {
    $backup = Join-Path $env:LOCALAPPDATA 'YouTubeTranscriptMobile\signing-v2'
    $keystore = Join-Path $backup 'release.p12'
    $passwordFile = Join-Path $backup 'password.dpapi'
    $certificate = Join-Path $backup 'certificate.der'
    $existingBackup = (Test-Path $keystore) -and (Test-Path $passwordFile) -and (Test-Path $certificate)
    if (-not $existingBackup -and ($hasCert -or $hasKey -or $hasPassword -or (Test-Path $backup))) {
        throw 'Partial existing setup detected. Do not generate a different signing key; recover the new-key backup first.'
    }
    try {
        if (-not $existingBackup) {
            $tool = Get-Command keytool -ErrorAction SilentlyContinue
            if ($tool) { $keytool = $tool.Source }
            elseif ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\keytool.exe'))) { $keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
            else { throw 'A Java JDK with keytool is required once for key generation. Install a JDK (e.g. Microsoft.OpenJDK.21), then retry.' }
            $bytes = New-Object byte[] 32
            $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
            try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
            $env:YT_ANDROID_BOOTSTRAP_PASSWORD = [Convert]::ToBase64String($bytes)
            [Array]::Clear($bytes,0,$bytes.Length)
            $tmp = Join-Path $env:LOCALAPPDATA ('YouTubeTranscriptMobile-signing-' + [Guid]::NewGuid().ToString('N'))
            New-Item -ItemType Directory -Path $tmp | Out-Null
            try {
                & $keytool -genkeypair -storetype PKCS12 -keystore (Join-Path $tmp 'release.p12') -alias release -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 12000 -dname 'CN=YouTube Transcript Mobile' -storepass:env YT_ANDROID_BOOTSTRAP_PASSWORD -keypass:env YT_ANDROID_BOOTSTRAP_PASSWORD -noprompt
                if ($LASTEXITCODE -ne 0) { throw 'Key generation failed.' }
                & $keytool -exportcert -storetype PKCS12 -keystore (Join-Path $tmp 'release.p12') -alias release -storepass:env YT_ANDROID_BOOTSTRAP_PASSWORD -file (Join-Path $tmp 'certificate.der')
                if ($LASTEXITCODE -ne 0) { throw 'Certificate export failed.' }
                ConvertTo-SecureString $env:YT_ANDROID_BOOTSTRAP_PASSWORD -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -Encoding ascii (Join-Path $tmp 'password.dpapi')
                New-Item -ItemType Directory -Force (Split-Path -Parent $backup) | Out-Null
                Move-Item -LiteralPath $tmp -Destination $backup
            } finally { if (Test-Path $tmp) { Remove-Item -LiteralPath $tmp -Recurse -Force } }
        } else {
            $secure = Get-Content -Raw $passwordFile | ConvertTo-SecureString
            $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
            try { $env:YT_ANDROID_BOOTSTRAP_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
            finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
        }
        $digest = (Get-FileHash $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($hasCert) {
            $current = (Invoke-Gh variable get $variable --repo $repo).Trim().ToLowerInvariant()
            if ($current -ne $digest) { throw 'Existing public certificate pin differs from local backup; refusing to replace it.' }
        } else { Invoke-Gh variable set $variable --repo $repo --body $digest }
        if (-not $hasKey) {
            [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore)) | & gh secret set $secretKey --repo $repo
            if ($LASTEXITCODE -ne 0) { throw 'Keystore upload failed. Retry with the same backup.' }
        }
        if (-not $hasPassword) {
            $env:YT_ANDROID_BOOTSTRAP_PASSWORD | & gh secret set $secretPassword --repo $repo
            if ($LASTEXITCODE -ne 0) { throw 'Password upload failed. Retry with the same backup.' }
        }
        Write-Host "New signing certificate configured: $digest"
        Write-Host "Private backup (Windows user protected password): $backup"
    } finally { Remove-Item Env:YT_ANDROID_BOOTSTRAP_PASSWORD -ErrorAction SilentlyContinue }
} else { Write-Host 'Permanent signing configuration already exists; not rotating it.' }

if (-not $NoPublish) {
    $tags = @(Invoke-Gh api "repos/$repo/releases?per_page=100" --paginate --jq '.[].tag_name')
    if ('android-v1.5.0' -notin $tags) {
        Invoke-Gh workflow run android-release.yml --repo $repo --ref master -f operation=release -f confirm=true
        Write-Host 'Publication dispatched. No Gradle compilation or application tests requested.'
    } else { Write-Host 'Android 1.5.0 is already published.' }
}
