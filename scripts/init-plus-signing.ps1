# Run once on your Windows PC. The private key stays in your Windows profile and GitHub Actions Secret.
# Running again reuses the saved bundle. Never upload bundle.json as a public file.
$ErrorActionPreference = 'Stop'
$repository = 'Ahobakachan/limusic-android'
$folder = Join-Path $env:LOCALAPPDATA 'LimusicPlusSigning'
$bundlePath = Join-Path $folder 'bundle.json'
New-Item -ItemType Directory -Force -Path $folder | Out-Null
if (-not (Test-Path $bundlePath)) {
    Write-Host 'A new key will require ONE last reinstall. If you already set up signing, restore your original bundle instead.'
    if ((Read-Host 'Type CREATE to create a permanent first key') -cne 'CREATE') { return }
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $random = New-Object byte[] 32
    $rng.GetBytes($random); $rng.Dispose()
    $password = [Convert]::ToBase64String($random).TrimEnd('=').Replace('+','-').Replace('/','_')
    $pfx = Join-Path $folder 'temporary.pfx'
    $cert = New-SelfSignedCertificate -Subject 'CN=Limusic Plus Preview' -KeyAlgorithm RSA -KeyLength 3072 -KeyExportPolicy Exportable -Type Custom -CertStoreLocation 'Cert:\CurrentUser\My' -NotAfter (Get-Date).AddYears(30)
    try {
        $secure = ConvertTo-SecureString $password -AsPlainText -Force
        Export-PfxCertificate -Cert $cert -FilePath $pfx -Password $secure | Out-Null
        $sha = [System.Security.Cryptography.SHA256]::Create()
        $fingerprint = ([BitConverter]::ToString($sha.ComputeHash($cert.RawData))).Replace('-','').ToLowerInvariant()
        $sha.Dispose()
        $bundle = @{
            pkcs12 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($pfx))
            password = $password
            certificateSha256 = $fingerprint
        } | ConvertTo-Json -Compress
        [IO.File]::WriteAllText($bundlePath, $bundle)
    } finally {
        if (Test-Path $pfx) { Remove-Item $pfx -Force }
        Remove-Item $cert.PSPath -Force -ErrorAction SilentlyContinue
    }
}
$bundle = [IO.File]::ReadAllText($bundlePath)
Write-Host "Private backup saved to $bundlePath. Keep it safe; never share it."
Set-Clipboard -Value $bundle
Start-Process "https://github.com/$repository/settings/secrets/actions/new"
Write-Host 'In GitHub, Name: PLUS_ANDROID_SIGNING. Paste the clipboard into Secret and click Add secret.'
Write-Host 'After saving, clear the clipboard. Do not send the key in chat.'
