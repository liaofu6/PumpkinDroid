$ErrorActionPreference = 'Stop'
$repo = 'liaofu6/PumpkinDroid'
$root = 'E:\PumpkinDroid'
$tag = 'v0.6.1'
$apk = 'PumpkinDroid-0.6.1-debug.apk'

$tmp = [IO.Path]::GetTempFileName()
[IO.File]::WriteAllText($tmp, "protocol=https`nhost=github.com`n`n")
$out = cmd /c "git credential fill < `"$tmp`"" 2>$null
Remove-Item $tmp -Force -ErrorAction SilentlyContinue
$dict = @{}
$out | ForEach-Object { if ($_ -match '^([^=]+)=(.*)$') { $dict[$matches[1]] = $matches[2] } }
$token = $dict['password']
if (-not $token) { throw 'no credential' }
$headers = @{ Authorization = "token $token"; 'User-Agent' = 'PumpkinDroid'; Accept = 'application/vnd.github+json' }

function Invoke-GitHub($method, $path, $body) {
    $params = @{ Uri = "https://api.github.com/repos/$repo$path"; Method = $method; Headers = $headers }
    if ($null -ne $body) {
        $params['Body'] = [Text.Encoding]::UTF8.GetBytes(($body | ConvertTo-Json -Depth 12 -Compress))
        $params['ContentType'] = 'application/json; charset=utf-8'
    }
    Invoke-RestMethod @params
}

$entries = @()
foreach ($line in (git -C $root show --name-status --format= HEAD)) {
    if (-not $line.Trim()) { continue }
    $parts = $line -split "`t"
    if ($parts[0] -eq 'D') {
        $entries += @{ path = $parts[1]; mode = '100644'; type = 'blob'; sha = $null }
    } else {
        $bytes = [IO.File]::ReadAllBytes((Join-Path $root $parts[1]))
        $blob = Invoke-GitHub 'POST' '/git/blobs' @{ content = [Convert]::ToBase64String($bytes); encoding = 'base64' }
        $entries += @{ path = $parts[1]; mode = '100644'; type = 'blob'; sha = $blob.sha }
        Write-Host "upload $($parts[1])"
    }
}

$ref = Invoke-GitHub 'GET' '/git/ref/heads/main' $null
$base = $ref.object.sha
$commit = Invoke-GitHub 'GET' "/git/commits/$base" $null
$tree = Invoke-GitHub 'POST' '/git/trees' @{ base_tree = $commit.tree.sha; tree = $entries }
$message = ((git -C $root log -1 --pretty=%B) -join "`n").Trim()
$newCommit = Invoke-GitHub 'POST' '/git/commits' @{ message = $message; tree = $tree.sha; parents = @($base) }
Invoke-GitHub 'PATCH' '/git/refs/heads/main' @{ sha = $newCommit.sha } | Out-Null
Write-Host "pushed $($newCommit.sha)"

$notes = [IO.File]::ReadAllText("$root\_notes.txt", [Text.Encoding]::UTF8)
$body = @{
    tag_name         = $tag
    target_commitish = 'main'
    name             = "PumpkinDroid $($tag.TrimStart('v'))"
    draft            = $false
    prerelease       = $false
    body             = $notes
} | ConvertTo-Json -Depth 4

$release = Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/releases" -Method Post -Headers $headers -Body ([Text.Encoding]::UTF8.GetBytes($body)) -ContentType 'application/json; charset=utf-8'
Write-Host "release: $($release.html_url)"

$uploadUrl = ($release.upload_url -replace '\{\?.*\}', '') + "?name=$apk"
$asset = Invoke-RestMethod -Uri $uploadUrl -Method Post -Headers $headers -InFile (Join-Path $root $apk) -ContentType 'application/vnd.android.package-archive' -TimeoutSec 300
Write-Host "apk: $($asset.name) $($asset.size) bytes"
Write-Host "url: $($asset.browser_download_url)"
