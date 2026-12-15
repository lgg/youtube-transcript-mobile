# Windows owner runner signing identity. Dot-source from android-ci.ps1.
function Get-SigningStore {
    if (-not $env:LOCALAPPDATA) { throw 'Windows user profile is unavailable.' }
    return Join-Path $env:LOCALAPPDATA 'LGG\AndroidSigning\youtube-transcript-mobile'
}

function Get-SigningPassword {
    $file = Join-Path (Get-SigningStore) 'password.dpapi'
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw 'Permanent signing password file missing; restore the original identity.' }
    return [System.Net.NetworkCredential]::new('', (ConvertTo-SecureString (Get-Content -LiteralPath $file -Raw).Trim())).Password
}

function Get-SigningCertificate {
    param([string]$Key)
    $certificate = Join-Path $env:RUNNER_TEMP ("yt-signing-cert-" + [guid]::NewGuid().ToString('N') + ".der")
    try {
        Invoke-Checked keytool @('-exportcert','-storetype','PKCS12','-keystore',$Key,'-alias','release','-storepass:env','ANDROID_RELEASE_KEYSTORE_PASSWORD','-file',$certificate)
        return (Get-FileHash $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
    } finally {
        if (Test-Path -LiteralPath $certificate) { Remove-Item -LiteralPath $certificate -Force }
    }
}

function Initialize-SigningStore {
    if ($env:GITHUB_REF -ne 'refs/heads/master' -or $env:GITHUB_EVENT_NAME -ne 'workflow_dispatch' -or $env:GITHUB_ACTOR -ne $env:GITHUB_REPOSITORY_OWNER) {
        throw 'Only an explicitly dispatched owner operation on master can provision the signing store.'
    }
    $dir = Get-SigningStore
    if (Test-Path -LiteralPath $dir) {
        Write-Output 'Signing store already exists. Refusing to replace it.'
        Confirm-SigningStore -AllowUnpinned
        return
    }
    if ($env:ANDROID_SIGNING_CERT_SHA256) { throw 'An identity is already pinned. Restore it rather than generate a new one.' }
    New-Item -ItemType Directory -Path $dir -Force | Out-Null
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
    Invoke-Checked icacls.exe @($dir,'/inheritance:r','/grant:r',"${identity}:(OI)(CI)F",'*S-1-5-18:(OI)(CI)F')
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $env:ANDROID_RELEASE_KEYSTORE_PASSWORD = [Convert]::ToBase64String($bytes)
    [Array]::Clear($bytes,0,$bytes.Length)
    try {
        $key = Join-Path $dir 'release.p12'
        ConvertTo-SecureString $env:ANDROID_RELEASE_KEYSTORE_PASSWORD -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath (Join-Path $dir 'password.dpapi') -Encoding ascii
        Invoke-Checked keytool @('-genkeypair','-storetype','PKCS12','-keystore',$key,'-alias','release','-keyalg','RSA','-keysize','3072','-sigalg','SHA256withRSA','-validity','12000','-dname','CN=YouTube Transcript Mobile Release','-storepass:env','ANDROID_RELEASE_KEYSTORE_PASSWORD','-keypass:env','ANDROID_RELEASE_KEYSTORE_PASSWORD','-noprompt')
        $actual = Get-SigningCertificate $key
        Set-Content -LiteralPath (Join-Path $dir 'certificate.sha256') -Value $actual -Encoding ascii
        Write-Output "ANDROID_SIGNING_CERT_SHA256=$actual"
    } finally { Remove-Item Env:ANDROID_RELEASE_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue }
}

function Confirm-SigningStore {
    param([switch]$AllowUnpinned)
    $dir = Get-SigningStore
    $key = Join-Path $dir 'release.p12'
    $pin = Join-Path $dir 'certificate.sha256'
    if (-not (Test-Path -LiteralPath $key -PathType Leaf) -or -not (Test-Path -LiteralPath $pin -PathType Leaf)) { throw 'Permanent Android signing store missing or incomplete. Restore the original key; never regenerate.' }
    $local = (Get-Content -LiteralPath $pin -Raw).Trim().ToLowerInvariant()
    if ($local -notmatch '^[0-9a-f]{64}$') { throw 'Invalid local certificate pin.' }
    if (-not $AllowUnpinned -or $env:ANDROID_SIGNING_CERT_SHA256) {
        if ($local -ne (Get-ExpectedFingerprint)) { throw 'Local signing certificate differs from pinned permanent identity.' }
    }
    $env:ANDROID_RELEASE_KEYSTORE_PASSWORD = Get-SigningPassword
    try {
        $actual = Get-SigningCertificate $key
        if ($actual -ne $local) { throw 'Signing certificate differs from pinned permanent identity.' }
        Write-Output "ANDROID_SIGNING_CERT_SHA256=$actual"
    } finally { Remove-Item Env:ANDROID_RELEASE_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue }
}
