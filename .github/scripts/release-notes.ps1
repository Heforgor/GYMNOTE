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

function Format-PublishedReadme([string]$Readme,[string]$Tag,[long]$Code) {
    $pattern = '(?m)^(?<bom>\uFEFF)?정식 출시 `[0-9]+\.[0-9]+\.[0-9]+` · versionCode `[0-9]+` · \[출시 노트\]\(release-notes/v[0-9]+\.[0-9]+\.[0-9]+\.md\) · \[GitHub 릴리스\]\(https://github\.com/Heforgor/GYMNOTE/releases/tag/v[0-9]+\.[0-9]+\.[0-9]+\)(?=\r?$)'
    $matches = [regex]::Matches($Readme,$pattern)
    if ($matches.Count -ne 1) { throw 'Expected exactly one README release information line.' }

    $line = $matches[0]
    $version = $Tag.Substring(1)
    $updated = $line.Groups['bom'].Value + ('정식 출시 `{0}` · versionCode `{1}` · [출시 노트](release-notes/{2}.md) · [GitHub 릴리스](https://github.com/Heforgor/GYMNOTE/releases/tag/{2})' -f $version,$Code,$Tag)
    $Readme.Remove($line.Index,$line.Length).Insert($line.Index,$updated)
}

function Update-PublishedReleaseNotes([string]$Tag,[long]$Code) {
    $readmePath = Join-Path (Get-Location).Path 'README.md'
    $unreleasedPath = Join-Path (Get-Location).Path 'release-notes/UNRELEASED.md'
    if (!(Test-Path -LiteralPath "release-notes/$Tag.md" -PathType Leaf)) { throw 'Missing published release notes.' }
    # Decode the bytes directly so a UTF-8 BOM is retained along with all line endings.
    $encoding = [Text.UTF8Encoding]::new($false,$true)
    $readme = $encoding.GetString([IO.File]::ReadAllBytes($readmePath))
    $updated = Format-PublishedReadme $readme $Tag $Code
    if ($updated -cne $readme) { [IO.File]::WriteAllBytes($readmePath,$encoding.GetBytes($updated)) }
    [IO.File]::WriteAllText($unreleasedPath,"# GYMNOTE $($releaseHeadings[7])`n")
    Get-ChildItem -LiteralPath 'release-notes' -File | Where-Object {
        $_.Name -match '^v[0-9]+\.[0-9]+\.[0-9]+(?:-rc\.[0-9]+)?\.md$' -and $_.Name -ne "$Tag.md"
    } | Remove-Item
}
