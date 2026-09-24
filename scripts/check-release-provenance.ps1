# Verifies that a built APK's embedded build provenance matches the commit it was
# built from, and that nothing was left uncommitted at build time.
#
# Why this exists: sidekick-tool 1.0.1 shipped an APK whose
# META-INF/version-control-info.textproto revision pointed at the *1.0.0* commit
# (60d8a8bf) while the APK content actually came from the 1.0.1 working tree.
# The 1.0.0 tree has a 2 KB PhotoReplacementHook stub; 1.0.1 has a 38 KB
# implementation. Anyone resolving source by that revision gets the wrong tree.
#
# Run this on the release APK before publishing:
#   ./scripts/check-release-provenance.ps1 -Apk path/to/sidekick-tool.apk
#
# ASCII-only on purpose: non-ASCII comments in .ps1 have proven unreliable.

[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Apk,

    # Git executable. Defaults to PATH lookup; pass an explicit path in
    # environments where git is installed but not on PATH.
    [string]$Git = 'git',

    # Pre-resolved HEAD sha. When supplied, git is not invoked at all and the
    # clean-tree check is skipped (use only where git cannot be run, e.g. from a
    # caller that already resolved HEAD itself).
    [string]$Head = ''
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $Apk -PathType Leaf)) {
    Write-Error "APK not found: $Apk"
}

if (-not $Head) {
    if (-not (Get-Command $Git -ErrorAction SilentlyContinue) -and -not (Test-Path -LiteralPath $Git)) {
        Write-Error ("Git executable not found ('$Git'). Install git, or pass -Git <path-to-git>.")
    }
}

function Get-GitValue([string[]]$GitArgs, [string]$Label) {
    # Runs git through a redirected Process rather than `& $Git @GitArgs`. In some
    # hosts inline output from a native program comes back empty and $LASTEXITCODE
    # stays unset, which would turn "the tree is dirty" into "no answer" and quietly
    # weaken the check this script exists to perform.
    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $Git
    $startInfo.Arguments = ($GitArgs -join ' ')
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $process = [System.Diagnostics.Process]::Start($startInfo)
    $out = $process.StandardOutput.ReadToEnd()
    $process.WaitForExit()
    $err = $process.StandardError.ReadToEnd()
    if ($process.ExitCode -ne 0) {
        Write-Error ("git $Label failed: " + ($out.Trim() + ' ' + $err.Trim()).Trim())
    }
    return $out.Trim()
}

if ($Head) {
    Write-Warning 'Using caller-supplied -Head; the clean-tree check is skipped.'
    $head = $Head.Trim().ToLowerInvariant()
} else {
    # 1. The working tree must be clean: an uncommitted version bump is exactly how
    #    the revision/content mismatch was introduced.
    $dirty = Get-GitValue @('status', '--porcelain') 'status'
    if ($dirty) {
        Write-Error ("Working tree is dirty; commit before building the release APK so the " +
            "embedded revision can identify the source. Uncommitted entries:`n$dirty")
    }

    $head = (Get-GitValue @('rev-parse', 'HEAD') 'rev-parse').ToLowerInvariant()
}

# 2. Read the provenance file straight out of the APK.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Apk).Path)
try {
    $entry = $zip.Entries | Where-Object { $_.FullName -eq 'META-INF/version-control-info.textproto' }
    if (-not $entry) {
        Write-Error ("META-INF/version-control-info.textproto is missing from $Apk.`n" +
            "This file is only produced for release builds: app/build.gradle.kts sets " +
            "packaging.resources.excludes += ""**"", so debug APKs carry no provenance " +
            "metadata. Point this check at the release APK you intend to publish.")
    }
    $reader = New-Object System.IO.StreamReader($entry.Open())
    try { $textproto = $reader.ReadToEnd() } finally { $reader.Dispose() }
} finally {
    $zip.Dispose()
}

$match = [regex]::Match($textproto, 'revision:\s*"([0-9a-fA-F]{40})"')
if (-not $match.Success) {
    Write-Error "No 40-hex revision found in version-control-info.textproto:`n$textproto"
}
$embedded = $match.Groups[1].Value

if ($embedded -ne $head) {
    Write-Error ("Release provenance mismatch.`n" +
        "  APK embeds : $embedded`n" +
        "  HEAD is    : $head`n" +
        "Rebuild from the committed revision, or commit the pending changes first.")
}

Write-Output "Release provenance OK: APK revision matches HEAD ($head)."
