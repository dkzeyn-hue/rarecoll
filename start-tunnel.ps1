$ErrorActionPreference = "Stop"
$bin = Join-Path $PSScriptRoot "cloudflared.exe"
if (!(Test-Path $bin)) {
  Write-Host "Downloading Cloudflare Tunnel..."
  Invoke-WebRequest -Uri "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe" -OutFile $bin
}
Write-Host "Keep this window open. Copy the https://....trycloudflare.com URL below."
& $bin tunnel --url http://127.0.0.1:8000
