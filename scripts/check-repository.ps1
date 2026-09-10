$ErrorActionPreference = 'Stop'

$forbidden = '(?i)(^|/)(work|decompiled|jadx-output|apktool-output|captures)/|\.(apk|apks|aab|dex|odex|vdex|oat|jks|keystore|p12|pem|key)$'
$tracked = @(git ls-files)
$bad = @($tracked | Where-Object { $_ -match $forbidden })

if ($bad.Count -gt 0) {
    Write-Error ("Forbidden files are tracked:`n" + ($bad -join "`n"))
}

$oversized = @()
foreach ($path in $tracked) {
    if (Test-Path -LiteralPath $path -PathType Leaf) {
        $item = Get-Item -LiteralPath $path
        if ($item.Length -gt 10MB) {
            $oversized += "$path ($($item.Length) bytes)"
        }
    }
}

if ($oversized.Count -gt 0) {
    Write-Error ("Unexpected files larger than 10 MiB are tracked:`n" + ($oversized -join "`n"))
}

Write-Output "Repository boundary check passed ($($tracked.Count) tracked files)."
