# Loaded by release.ps1 and the GitHub publish workflow.
$releaseHeadings = @(
    '업데이트 요약'
    '주요 기능 추가'
    '기능 개선'
    '디자인 및 UI 개선'
    '오류 수정'
    '버전 정보'
    'APK SHA-256'
    '미출시'
)

function Format-ReleaseChanges([string]$Notes) {
    $parts = @{}
    $heading = $null
    foreach ($line in ($Notes -split '\r?\n')) {
        if ($line -match '^# GYMNOTE(?:\s|$)') { continue }
        if ($line -match '^## (.+?)\s*$') {
            $heading = $Matches[1]
            if ($heading -notin $releaseHeadings[0..4] -or $parts.ContainsKey($heading)) {
                throw "Unexpected or duplicate release section: $heading"
            }
            $parts[$heading] = [System.Collections.Generic.List[string]]::new()
        } elseif ($heading) {
            $parts[$heading].Add($line)
        } elseif ($line.Trim()) {
            throw 'Put each change under a release section heading.'
        }
    }
    $blocks = @(foreach ($name in $releaseHeadings[0..4]) {
        if ($parts.ContainsKey($name)) {
            $body = ($parts[$name] -join "`n").Trim()
            if ($body) { "## $name`n`n$body" }
        }
    })
    if (!$blocks.Count) { throw 'Add at least one release change.' }
    $blocks -join "`n`n"
}

function Format-ReleaseBody([string]$Changes,[string]$Version,[long]$Code,[string]$Package,[string]$Hash) {
    "$Changes`n`n## $($releaseHeadings[5])`n`n- versionName: $Version`n- versionCode: $Code`n- applicationId: $Package`n`n## $($releaseHeadings[6])`n`n$Hash`n"
}

function Update-PublishedReleaseNotes([string]$Tag,[long]$Code) {
    $readmePath = Join-Path (Get-Location).Path 'README.md'
    $unreleasedPath = Join-Path (Get-Location).Path 'release-notes/UNRELEASED.md'
    $readme = [IO.File]::ReadAllText($readmePath)
    $version = $Tag.Substring(1)
    $pattern = '(?m)^.*versionCode `[0-9]+`.*\(release-notes/v[0-9.]+\.md\).*\(https://github\.com/Heforgor/GYMNOTE/releases/tag/v[0-9.]+\)[^\r\n]*'
    $match = [regex]::Match($readme,$pattern)
    if (!$match.Success) { throw 'Unable to locate the README release links.' }
    $updated = [regex]::Replace($match.Value,'(?<=release-notes/)v[0-9.]+(?=\.md)', $Tag)
    $updated = [regex]::Replace($updated,'(?<=/releases/tag/)v[0-9.]+', $Tag)
    $updated = [regex]::Replace($updated,'(?<=versionCode `)[0-9]+', [string]$Code)
    $updated = [regex]::Replace($updated,'(?<=`)[0-9]+\.[0-9]+\.[0-9]+(?=`)', $version)
    if (!(Test-Path -LiteralPath "release-notes/$Tag.md" -PathType Leaf)) { throw 'Missing published release notes.' }
    [IO.File]::WriteAllText($readmePath,$readme.Remove($match.Index,$match.Length).Insert($match.Index,$updated))
    [IO.File]::WriteAllText($unreleasedPath,"# GYMNOTE $($releaseHeadings[7])`n")
    Get-ChildItem -LiteralPath 'release-notes' -File | Where-Object {
        $_.Name -match '^v[0-9]+\.[0-9]+\.[0-9]+(?:-rc\.[0-9]+)?\.md$' -and $_.Name -ne "$Tag.md"
    } | Remove-Item
}
