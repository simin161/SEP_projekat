# Glumi PSP core prema card-qr plug-inu (lokalni demo i test integracije).
# Potpis je isti kao u ugovoru (docs/student2/plugin-psp-ugovor.md, sekcija 2):
#   kanonski tekst = METHOD \n PATH \n X-Timestamp \n hex(sha256(telo)),  X-Signature = Base64(HMAC-SHA256)
#
# Novi pokusaj:   .\psp-sim.ps1 -Method IPS_QR -Amount 350
#                 .\psp-sim.ps1 -Method CARD -Amount 350 -ReturnUrl http://localhost:5173/checkout/demo
# Isti ponovo:    .\psp-sim.ps1 -Method IPS_QR -Amount 350 -AttemptId <id>     (200 i isti odgovor)
# Stanje:         .\psp-sim.ps1 -Status <attemptId>
param(
    [ValidateSet('IPS_QR', 'CARD')] [string] $Method = 'IPS_QR',
    [decimal] $Amount = 350,
    [string] $Currency = 'RSD',
    [string] $BankMerchantId = 'PARKING-001',
    [string] $ReturnUrl = 'http://localhost:5173/checkout/demo',
    [string] $AttemptId = ([guid]::NewGuid().ToString()),
    [string] $Status,
    [string] $PluginUrl = 'http://localhost:8083',
    # Lokalni kljuc iz application-local.yml plug-ina; na pravom okruzenju dolazi iz PSP_API_SECRET.
    [string] $Secret = $(if ($env:PSP_API_SECRET) { $env:PSP_API_SECRET } else { 'dev-psp-plugin-secret-change-me' })
)

$ErrorActionPreference = 'Stop'
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Get-Signature([string] $httpMethod, [string] $path, [string] $timestamp, [byte[]] $bodyBytes) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    $bodyHash = -join ($sha.ComputeHash($bodyBytes) | ForEach-Object { $_.ToString('x2') })
    $canonical = "$httpMethod`n$path`n$timestamp`n$bodyHash"
    $hmac = New-Object System.Security.Cryptography.HMACSHA256 (, $utf8.GetBytes($Secret))
    [Convert]::ToBase64String($hmac.ComputeHash($utf8.GetBytes($canonical)))
}

if ($Status) {
    $path = "/api/v1/attempts/$Status"
    $bodyBytes = [byte[]]@()
    $httpMethod = 'GET'
} else {
    $path = '/api/v1/attempts'
    $inv = [System.Globalization.CultureInfo]::InvariantCulture
    # Telo se pravi kao tacan String: potpisuje se upravo ono sto se salje.
    $json = '{"attemptId":"' + $AttemptId + '","method":"' + $Method + '","amount":' + $Amount.ToString('0.00', $inv) +
            ',"currency":"' + $Currency + '","bankMerchantId":"' + $BankMerchantId + '"'
    if ($Method -eq 'CARD') { $json += ',"returnUrl":"' + $ReturnUrl + '"' }
    $json += '}'
    $bodyBytes = $utf8.GetBytes($json)
    $httpMethod = 'POST'
}

$ts = [string][DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$headers = @{ 'X-Timestamp' = $ts; 'X-Signature' = (Get-Signature $httpMethod $path $ts $bodyBytes) }

try {
    if ($httpMethod -eq 'POST') {
        $response = Invoke-WebRequest -UseBasicParsing -Method Post -Uri "$PluginUrl$path" -Headers $headers `
            -ContentType 'application/json' -Body $bodyBytes
    } else {
        $response = Invoke-WebRequest -UseBasicParsing -Method Get -Uri "$PluginUrl$path" -Headers $headers
    }
    Write-Output "HTTP $([int]$response.StatusCode)"
    $response.Content | ConvertFrom-Json | Format-List
} catch {
    $code = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'bez odgovora' }
    Write-Output "HTTP $code"
    if ($_.ErrorDetails) { Write-Output $_.ErrorDetails.Message } else { Write-Output $_.Exception.Message }
}
