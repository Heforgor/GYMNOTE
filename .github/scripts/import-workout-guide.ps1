param(
    [Parameter(Mandatory = $true)][string]$SourceZip
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$repo = Resolve-Path (Join-Path $PSScriptRoot '../..')
$mapping = Import-Csv -LiteralPath (Join-Path $repo 'catalog/workout-guide-mapping.tsv') -Delimiter "`t" -Encoding UTF8
$seen = @{}
foreach ($row in $mapping) {
    if ($row.exerciseId -notmatch '^(exercises-dataset:[0-9]{4}|gymnote-[a-z0-9-]+)$' -or
        $row.slug -notmatch '^[a-z0-9-]+$' -or $row.kind -notin @('exact', 'similar', 'fallback') -or $seen.ContainsKey($row.exerciseId)) {
        throw "Invalid or duplicate mapping for $($row.exerciseId)"
    }
    $seen[$row.exerciseId] = $row.slug
}

function Read-ZipText($archive, [string]$path) {
    $entry = $archive.GetEntry($path)
    if ($null -eq $entry) { throw "Missing ZIP entry: $path" }
    $reader = [IO.StreamReader]::new($entry.Open(), [Text.Encoding]::UTF8)
    try { $reader.ReadToEnd() } finally { $reader.Dispose() }
}

function Write-ZipText($archive, [string]$path, [string]$content) {
    $entry = $archive.CreateEntry($path, [IO.Compression.CompressionLevel]::Optimal)
    $entry.LastWriteTime = [DateTimeOffset]::new(2026, 1, 1, 0, 0, 0, [TimeSpan]::Zero)
    $writer = [IO.StreamWriter]::new($entry.Open(), [Text.UTF8Encoding]::new($false))
    try { $writer.Write($content) } finally { $writer.Dispose() }
}

$source = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $SourceZip))
$target = Join-Path $repo 'app/src/main/assets/catalog/workout-guide.pack'
$temporary = Join-Path (Split-Path $target) ([IO.Path]::GetRandomFileName())
try {
    $base = 'workout-guide-main/packages/workout-guide'
    $catalog = ConvertFrom-Json (Read-ZipText $source "$base/manifest.json")
    if ($catalog.Count -ne 302) { throw 'Unexpected source manifest. Review the mappings before updating the pack.' }
    $bySlug = @{}
    foreach ($exercise in $catalog) { $bySlug[$exercise.slug] = $exercise }
    $everkinetic = @{
        'everkinetic-barbell-curl' = @('0211', 'Bicep_curls_with_barbell_1.svg')
        'everkinetic-barbell-preacher' = @('0239', 'Preacher_curl_with_barbell_1.svg')
    }
    foreach ($slug in $everkinetic.Keys) {
        $sourceId, $commonsFile = $everkinetic[$slug]
        $bySlug[$slug] = [pscustomobject]@{
            slug = $slug
            frames = @([pscustomobject]@{
                index = 1
                path = "assets/$slug/frame-1.svg"
                attribution = @{
                    creator = 'Everkinetic'
                    source = "https://commons.wikimedia.org/wiki/File:$commonsFile"
                    original = "https://github.com/everkinetic/data/blob/main/src/exercises/$sourceId/$sourceId-relaxation.svg"
                    license = 'CC BY-SA 3.0'
                    licenseUrl = 'https://creativecommons.org/licenses/by-sa/3.0/'
                }
            })
        }
    }
    $animated = @{}
    foreach ($row in $mapping) {
        if ($row.kind -ne 'fallback') { $animated[$row.slug] = $true }
    }
    $slugs = @($mapping.slug | Sort-Object -Unique)
    $selected = foreach ($slug in $slugs) {
        if (!$bySlug.ContainsKey($slug)) { throw "Missing source exercise: $slug" }
        $exercise = $bySlug[$slug]
        if (!$animated.ContainsKey($slug)) { $exercise.frames = @($exercise.frames | Where-Object index -EQ 1) }
        $exercise
    }
    $pack = [IO.Compression.ZipFile]::Open($temporary, [IO.Compression.ZipArchiveMode]::Create)
    try {
        $colors = @{}
        $frameCount = 0
        foreach ($exercise in $selected) {
            foreach ($index in $(if ($animated.ContainsKey($exercise.slug)) { 1..3 } else { 1 })) {
                $frame = @($exercise.frames | Where-Object { $_.index -eq $index })
                $supplement = $everkinetic.ContainsKey($exercise.slug)
                $expectedLicense = if ($supplement) { 'CC BY-SA 3.0' } else { 'CC BY-SA 4.0' }
                if ($frame.Count -ne 1 -or $frame[0].attribution.license -ne $expectedLicense -or
                    $frame[0].path -ne "assets/$($exercise.slug)/frame-$index.svg") { throw "Invalid frame: $($exercise.slug)/$index" }
                $svg = if ($supplement) {
                    $sourceId = $everkinetic[$exercise.slug][0]
                    [IO.File]::ReadAllText((Join-Path $repo "catalog/workout-guide-stills/$sourceId.svg"), [Text.Encoding]::UTF8)
                } else { Read-ZipText $source "$base/$($frame[0].path)" }
                [xml]$doc = $svg
                $viewBox = $doc.DocumentElement.GetAttribute('viewBox')
                $unsupported = if ($supplement) {
                    $viewBox -notmatch '^0 0 [0-9.]+ [0-9.]+$' -or
                        $doc.SelectNodes('//*[local-name() != "path" and local-name() != "g" and local-name() != "svg"] | //*[@transform or @style]').Count -ne 0
                } else {
                    $viewBox -ne '0 0 512 512' -or
                        $doc.SelectNodes('//*[local-name() != "path" and local-name() != "svg"]').Count -ne 0
                }
                if ($doc.DocumentElement.Name -ne 'svg' -or $unsupported -or
                    $doc.SelectNodes('//*[local-name() = "path"]').Count -lt 1) {
                    throw "Unsupported SVG in $($exercise.slug)/$index"
                }
                foreach ($p in $doc.SelectNodes('//*[local-name() = "path"]')) { $colors[$p.GetAttribute('fill')] = $true }
                Write-ZipText $pack $frame[0].path $svg
                $frameCount++
            }
        }
        Write-ZipText $pack 'mapping.json' (ConvertTo-Json -InputObject @($mapping) -Depth 4 -Compress)
        Write-ZipText $pack 'attribution.json' (ConvertTo-Json -InputObject @($selected) -Depth 15 -Compress)
        Write-ZipText $pack 'LICENSE-ASSETS' (Read-ZipText $source "$base/LICENSE-ASSETS")
        Write-ZipText $pack 'ATTRIBUTION.md' (Read-ZipText $source "$base/ATTRIBUTION.md")
    } finally { $pack.Dispose() }
    Move-Item -LiteralPath $temporary -Destination $target -Force
    Write-Output "$($mapping.Count) exercise IDs, $($slugs.Count) artwork sets, $frameCount originals, $((Get-Item -LiteralPath $target).Length) bytes"
    Write-Output ('SVG fills: ' + ($colors.Keys -join ', '))
} finally {
    $source.Dispose()
    if (Test-Path -LiteralPath $temporary) { Remove-Item -LiteralPath $temporary }
}
