#requires -Version 5.1
$ErrorActionPreference = "Stop"

$repo = "shietgrupe-cpu13/supreme-dollop"
$alias = "workflowradar"
$signingDir = Join-Path $env:LOCALAPPDATA "WorkflowRadar"
$keystorePath = Join-Path $signingDir "workflow-radar-release.p12"
$passwordPath = Join-Path $signingDir "workflow-radar-release-password.dpapi"

$gh = Get-Command gh -ErrorAction SilentlyContinue
$keytool = Get-Command keytool -ErrorAction SilentlyContinue
if (-not $gh) { throw "GitHub CLI (gh) was not found. Install it, then run gh auth login." }
if (-not $keytool) { throw "keytool was not found. Install a JDK or add Android Studio's jbr\bin folder to PATH." }
& $gh.Source auth status --hostname github.com
if ($LASTEXITCODE -ne 0) { throw "GitHub CLI is not authenticated. Run gh auth login and retry." }

New-Item -ItemType Directory -Force -Path $signingDir | Out-Null

if (Test-Path $keystorePath) {
    if (-not (Test-Path $passwordPath)) {
        throw "A signing keystore exists but its local DPAPI password file is missing. Do not overwrite it; restore the matching password backup first."
    }
    $securePassword = Get-Content -Raw -Path $passwordPath | ConvertTo-SecureString
    $password = [System.Net.NetworkCredential]::new("", $securePassword).Password
} else {
    $randomBytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($randomBytes) } finally { $rng.Dispose() }
    $password = [BitConverter]::ToString($randomBytes).Replace("-", "")
    [Array]::Clear($randomBytes, 0, $randomBytes.Length)

    & $keytool.Source -genkeypair -noprompt `
        -keystore $keystorePath -storetype PKCS12 `
        -alias $alias -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass $password -keypass $password `
        -dname "CN=Workflow Radar, OU=Development, O=Workflow Radar, C=PH"
    if ($LASTEXITCODE -ne 0) { throw "keytool could not create the signing key." }

    $securePassword = ConvertTo-SecureString $password -AsPlainText -Force
    ConvertFrom-SecureString $securePassword | Set-Content -Path $passwordPath -Encoding ASCII
}

$keyBase64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystorePath))
& $gh.Source secret set RADAR_KEYSTORE_BASE64 --repo $repo --body $keyBase64
if ($LASTEXITCODE -ne 0) { throw "Could not save the keystore as a GitHub Actions secret." }

& $gh.Source secret set RADAR_KEYSTORE_PASSWORD --repo $repo --body $password
if ($LASTEXITCODE -ne 0) { throw "Could not save the keystore password as a GitHub Actions secret." }

& $gh.Source secret set RADAR_KEY_ALIAS --repo $repo --body $alias
if ($LASTEXITCODE -ne 0) { throw "Could not save the key alias as a GitHub Actions secret." }

& $gh.Source secret set RADAR_KEY_PASSWORD --repo $repo --body $password
if ($LASTEXITCODE -ne 0) { throw "Could not save the key password as a GitHub Actions secret." }

& $gh.Source variable set RADAR_SIGNING_READY --repo $repo --body true
if ($LASTEXITCODE -ne 0) { throw "Could not enable signed release builds." }

& $gh.Source workflow run android-release.yml --repo $repo --ref main
if ($LASTEXITCODE -ne 0) { throw "Secrets were saved, but the release workflow could not be dispatched. Run gh workflow run android-release.yml --repo $repo --ref main." }

Write-Host ""
Write-Host "Persistent signing is configured. The release build has been started."
Write-Host "The keystore backup is at: $keystorePath"
Write-Host "Keep that keystore safe; do not commit it or share it."
Write-Host "The password backup is protected for this Windows user at: $passwordPath"
