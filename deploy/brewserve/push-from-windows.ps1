# Copies a committed version of UniService to BREWSERVE and runs update.sh there.
#   powershell -File deploy\brewserve\push-from-windows.ps1 [-Ref origin/develop]
# Needs SSH access to BREWSERVE (key ~/.ssh/brewserv_claude). Only committed files are sent; .env.production on the server is kept.
param(
    [string]$Ref = "origin/develop",
    [string]$Server = "israel@192.168.0.52",
    [string]$Key = "$HOME\.ssh\brewserv_claude",
    [string]$Dir = "uniservice"
)
$ErrorActionPreference = "Stop"
git fetch origin | Out-Null
$sha = (git rev-parse --short $Ref).Trim()
$archive = Join-Path $env:TEMP "uniservice-$sha.tar"
git archive --format=tar -o $archive $Ref
if ($LASTEXITCODE -ne 0) { throw "git archive failed" }
Write-Host "==> Sending $Ref ($sha) to ${Server}:~/$Dir"
scp -q -i $Key $archive "${Server}:/tmp/uniservice-$sha.tar"
if ($LASTEXITCODE -ne 0) { throw "copy failed" }
ssh -i $Key $Server "mkdir -p ~/$Dir && cd ~/$Dir && find . -mindepth 1 -maxdepth 1 ! -name .env.production -exec rm -rf {} + && tar xf /tmp/uniservice-$sha.tar && rm /tmp/uniservice-$sha.tar && echo $sha > VERSION && chmod +x deploy/brewserve/*.sh && ./deploy/brewserve/update.sh"
if ($LASTEXITCODE -ne 0) { throw "update on the server failed" }
Remove-Item $archive
