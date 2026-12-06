#requires -Version 5.1
[CmdletBinding(DefaultParameterSetName='Release')]
param(
    [Parameter(Mandatory,ParameterSetName='Setup')][switch]$Setup,
    [Parameter(Mandatory,ParameterSetName='Validate')][switch]$ValidateOnly,
    [Parameter(ParameterSetName='Release')]
    [Parameter(Mandatory,ParameterSetName='Validate')]
    [ValidatePattern('^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$')][string]$Version,
    [Parameter(ParameterSetName='Release')]
    [Parameter(ParameterSetName='Validate')][string]$NotesFile
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = 'Heforgor/GYMNOTE'
$packageId = 'com.heforgor.gymnote'
$config = Join-Path $env:LOCALAPPDATA 'GYMNOTE\release-profile.xml'
$utf8 = New-Object System.Text.UTF8Encoding($false,$true)
$nl = [Environment]::NewLine

function Run([string]$Program,[string[]]$Arguments,[string]$Action) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Action failed (exit $LASTEXITCODE)." }
}

function ReadText([string]$Path) { [IO.File]::ReadAllText($Path,$utf8) }
function WriteText([string]$Path,[string]$Text) { [IO.File]::WriteAllText($Path,$Text,$utf8) }

function RequirePath([string]$Path,[bool]$Directory = $false) {
    $item = Get-Item -LiteralPath $Path -ErrorAction Stop
    if ($item.PSIsContainer -ne $Directory) { throw 'Invalid path type.' }
    $item.FullName
}

function CheckProfile($Profile) {
    $null = RequirePath (Join-Path $Profile.JavaHome 'bin\java.exe')
    if ((ReadText (Join-Path $Profile.JavaHome 'release')) -notmatch '(?m)^JAVA_VERSION="21(?:[.+"]|$)') {
        throw 'Select the existing Android Studio Gradle JDK 21.'
    }
    $null = RequirePath (Join-Path $Profile.SdkHome 'build-tools\35.0.0\apksigner.bat')
    $null = RequirePath (Join-Path $Profile.SdkHome 'build-tools\35.0.0\aapt.exe')
    $key = RequirePath $Profile.KeyStore
    if ($key.StartsWith($PSScriptRoot.TrimEnd('\') + '\',[StringComparison]::OrdinalIgnoreCase)) {
        throw 'Keep the existing keystore outside the repository.'
    }
}

function GradleValue([string]$Text,[string]$Name,[string]$Pattern) {
    $found = [regex]::Matches($Text,"(?m)^[ \t]*$Name[ \t]*=[ \t]*($Pattern)[ \t]*\r?$")
    if ($found.Count -ne 1) { throw "Expected one Gradle $Name declaration." }
    $found[0].Groups[1].Value.Trim('"')
}

function VersionedGradle([string]$Text,[string]$Name,[long]$Code) {
    $updated = [regex]::Replace($Text,'(?m)^([ \t]*versionName[ \t]*=[ \t]*)"[^"]+"',('$'+'{1}"'+$Name+'"'))
    $updated = [regex]::Replace($updated,'(?m)^([ \t]*versionCode[ \t]*=[ \t]*)[0-9]+',('$'+'{1}'+$Code))
    if ((GradleValue $updated versionName '"[^"]+"') -ne $Name -or
        [int](GradleValue $updated versionCode '[0-9]+') -ne $Code) { throw 'Version update validation failed.' }
    $updated
}

function ApkInfo([string]$Path) {
    $signers = @(Run $apksigner @('verify','--verbose','--print-certs',$Path) 'Verify APK signature' | ForEach-Object {
        if ($_ -match '^Signer #[0-9]+ certificate SHA-256 digest: ([a-fA-F0-9]{64})\s*$') { $Matches[1].ToLowerInvariant() }
    })
    if ($signers.Count -ne 1) { throw 'Expected exactly one APK signer.' }
    $package = @(Run $aapt @('dump','badging',$Path) 'Read APK manifest' | Where-Object { $_ -like 'package:*' })
    if ($package.Count -ne 1 -or $package[0] -notmatch "^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'") {
        throw 'Unable to read package and version from APK.'
    }
    [pscustomobject]@{ Package=$Matches[1]; Code=[int]$Matches[2]; Version=$Matches[3]; Signer=$signers[0] }
}

function RequireReleaseCI([string]$Commit,[string]$Branch) {
    $runs = @(Run $gh @('run','list','--repo',$repo,'--workflow','android.yml','--branch',$Branch,
        '--commit',$Commit,'--limit','1','--json','databaseId,headSha,status,conclusion,url') 'Find required Android CI' |
        ConvertFrom-Json)
    if ($runs.Count -ne 1) { throw "No Android CI result for $Commit." }
    $run = $runs[0]
    if ($run.headSha -ne $Commit -or $run.status -ne 'completed' -or $run.conclusion -ne 'success') {
        throw "Required Android CI has not passed for $Commit. $($run.url)"
    }
    $details = Run $gh @('run','view',[string]$run.databaseId,'--repo',$repo,
        '--json','headSha,status,conclusion,jobs') 'Verify required Android CI jobs' | ConvertFrom-Json
    foreach ($job in 'build','instrumented') {
        if (@($details.jobs | Where-Object { $_.name -eq $job -and $_.status -eq 'completed' -and $_.conclusion -eq 'success' }).Count -ne 1 -or
            $details.headSha -ne $Commit -or $details.status -ne 'completed' -or $details.conclusion -ne 'success') {
            throw "Required CI job $job has not passed for $Commit. $($run.url)"
        }
    }
    Write-Host "Android CI passed: $($run.url)"
}

function FileHash([string]$Path) { (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant() }

function TryBuildFingerprint([string]$Commit,[string]$Version,[long]$Code,[string]$Signer) {
    try { BuildFingerprint $Commit $Version $Code $Signer }
    catch { Write-Warning 'Build input identity could not be verified. Candidate caching is disabled.' }
}

function BuildFingerprint([string]$Commit,[string]$Version,[long]$Code,[string]$Signer) {
    # Custom Gradle configuration and ignored inputs outside the known generated paths are cache misses.
    $gradleUserDir = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $env:USERPROFILE '.gradle' }
    foreach ($path in 'gradle.properties','init.gradle','init.gradle.kts','init.d') {
        if (Test-Path -LiteralPath (Join-Path $gradleUserDir $path)) { return }
    }
    if (Get-ChildItem Env: | Where-Object { $_.Name -match '^(ORG_GRADLE_PROJECT_|GRADLE_OPTS$|JAVA_OPTS$|JAVA_TOOL_OPTIONS$|JDK_JAVA_OPTIONS$|_JAVA_OPTIONS$)' }) { return }
    $ignored = @(Run git @('-c','core.quotePath=false','ls-files','--others','--ignored','--exclude-standard','--directory') 'Check ignored build inputs')
    if ($ignored | Where-Object { $_ -notmatch '^(?:(?:app/)?(?:build|\.gradle|\.kotlin)/|\.idea/|local\.properties$|app/release/GYMNOTE-v[0-9.]+\.apk$)' }) { return }

    $identity = @( 'release-candidate-v1', $Commit, $Version, $Code, $Signer,
        $PSScriptRoot, $profile.JavaHome, $profile.SdkHome, $gradleUserDir, $profile.KeyCredential.UserName,
        (FileHash $profile.KeyStore) )
    $tracked = @(Run git @('-c','core.quotePath=false','ls-files') 'List checked out build inputs')
    foreach ($path in $tracked + @('local.properties')) {
        if (Test-Path -LiteralPath $path -PathType Leaf) {
            $identity += "$path $(FileHash $path)"
        } elseif ($path -ne 'local.properties') { return }
    }
    $toolRoots = @((Join-Path $profile.JavaHome 'release'),(Join-Path $profile.JavaHome 'lib/modules'),
        (Join-Path $profile.JavaHome 'bin'),
        (Join-Path $profile.SdkHome 'build-tools/35.0.0'),(Join-Path $profile.SdkHome 'platforms/android-35'),
        (Join-Path $gradleUserDir 'caches/modules-2/files-2.1'))
    foreach ($root in $toolRoots) {
        if (!(Test-Path -LiteralPath $root)) { return }
        foreach ($file in (Get-ChildItem -LiteralPath $root -File -Recurse | Sort-Object FullName)) {
            $identity += "$($file.FullName) $(FileHash $file.FullName)"
        }
    }
    $digest = [Security.Cryptography.SHA256]::Create()
    try { ([BitConverter]::ToString($digest.ComputeHash($utf8.GetBytes(($identity -join "`n"))))).Replace('-','').ToLowerInvariant() }
    finally { $digest.Dispose() }
}

function BuildSignedApk([string]$Log) {
    # Windows PowerShell can turn native stderr into a terminating error under Stop.
    $ErrorActionPreference = 'Continue'
    & .\gradlew.bat ':app:assembleRelease' '-PgymnoteSignRelease=true' '--no-daemon' '--console=plain' --stacktrace 2>&1 |
        Out-File -LiteralPath $Log -Encoding utf8 -ErrorAction Stop
    if ($LASTEXITCODE -ne 0) {
        Get-Content -LiteralPath $Log -Tail 60 | Write-Host
        throw "Signed Release build failed. Full log: $Log"
    }
    Write-Host "Signed Release build passed. Log: $Log"
}

function CheckOutgoingPath([string]$Path) {
    if ($Path -match '(?i)(^|/)(?:\.env[^/]*|local\.properties|(?:signing|keystore)\.properties|release-profile\.xml|google-services\.json)(?:$|/)' -or
        $Path -match '(?i)\.(?:jks|keystore|p12|pfx|pem|key|csv|db|sqlite3?|bak|apk|aab|zip|7z|tar|gz)$') {
        throw 'An outgoing commit contains a restricted filename or file type. Review the pending commits locally.'
    }
}

function PublishedVersion([string]$Tag) {
    if ($Tag -notmatch '^v?([0-9]+\.[0-9]+\.[0-9]+)$') { throw 'Unrecognized published stable version.' }
    $Matches[1]
}

function ResolveGitHubCli {
    $command = Get-Command gh.exe -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    $installed = Join-Path $env:ProgramFiles 'GitHub CLI\gh.exe'
    if (Test-Path -LiteralPath $installed -PathType Leaf) { return $installed }
    throw 'Install GitHub CLI and open a fresh terminal before running a release.'
}

function RemoteRefs {
    @(Run git @('ls-remote','--refs','origin',$branchRef,$tagRef,$legacyTagRef) 'Inspect remote branch and both tag formats')
}

function ReleaseTags {
    @(Run $gh @('api','--paginate',"repos/$repo/releases",'--jq','.[].tag_name') 'Check GitHub release names')
}

function CheckWorktree([string[]]$Allowed) {
    $changed = @(Run git @('diff','--name-only','HEAD') 'Check tracked files') +
        @(Run git @('ls-files','--others','--exclude-standard') 'Check untracked files')
    if ($changed | Where-Object { $_ -and $_ -notin $Allowed }) { throw 'Unexpected worktree changes.' }
}

$releaseLock = $null
$toolEnvironment = @{}
Push-Location -LiteralPath $PSScriptRoot
try {
    if ($Setup) {
        $jdk = RequirePath (Read-Host 'Existing Gradle JDK 21 directory') $true
        $sdk = Read-Host 'Android SDK directory (Enter for Windows default)'
        if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
        $sdk = RequirePath $sdk $true
        $key = RequirePath (Read-Host 'Path to the existing gymnote-release.jks')
        $alias = Read-Host 'Existing signing alias'
        if (-not $alias) { throw 'The existing alias is required.' }
        $profile = [pscustomobject]@{JavaHome=$jdk;SdkHome=$sdk;KeyStore=$key}
        CheckProfile $profile
        $storeSecret = Read-Host 'Existing keystore password' -AsSecureString
        $keySecret = Read-Host 'Existing key password (re-enter it if identical)' -AsSecureString
        if (!$storeSecret.Length -or !$keySecret.Length) { throw 'Both passwords are required.' }
        $profile | Add-Member NoteProperty StoreCredential ([pscredential]::new($alias,$storeSecret))
        $profile | Add-Member NoteProperty KeyCredential ([pscredential]::new($alias,$keySecret))
        [IO.Directory]::CreateDirectory((Split-Path -Parent $config)) | Out-Null
        $profile | Export-Clixml -LiteralPath $config
        Write-Host 'Saved the Windows-user encrypted signing profile outside the repository.'
        return
    }

    $gradlePath = Join-Path $PSScriptRoot 'app\build.gradle.kts'
    $originalGradle = ReadText $gradlePath
    $current = GradleValue $originalGradle versionName '"[0-9]+\.[0-9]+\.[0-9]+"'
    $currentCode = [int](GradleValue $originalGradle versionCode '[0-9]+')
    if ((GradleValue $originalGradle applicationId '"[^"]+"') -ne $packageId) { throw 'Unexpected applicationId.' }
    . ([scriptblock]::Create((ReadText (Join-Path $PSScriptRoot '.github/scripts/release-notes.ps1'))))
    if (!$ValidateOnly) {
        $gh = ResolveGitHubCli
        $latest = Run $gh @('api',"repos/$repo/releases/latest") 'Read latest published release' | ConvertFrom-Json
        $previousTag = $latest.tag_name
        $previousVersion = PublishedVersion $previousTag
        if (!$Version) {
            $published = [version]$previousVersion
            $Version = '{0}.{1}.{2}' -f $published.Major,$published.Minor,($published.Build + 1)
        }
        if ([version]$Version -le [version]$previousVersion) { throw "Choose a version newer than $previousTag." }
        if (!$NotesFile) { $NotesFile = Join-Path $PSScriptRoot 'release-notes/UNRELEASED.md' }
    }
    if ([version]$Version -le [version]$current) { throw "Choose a version newer than $current." }
    $tag = "v$Version"
    $notesPath = Join-Path $PSScriptRoot "release-notes\$tag.md"
    if (Test-Path -LiteralPath $notesPath) { throw 'Release notes already exist for that version.' }
    $changelogPath = Join-Path $PSScriptRoot 'CHANGELOG.md'
    $changelog = ReadText $changelogPath
    if ($changelog -match "(?m)^##[ \t]+$([regex]::Escape($tag))(?=\s|$)") { throw 'The version already exists in CHANGELOG.' }
    if ($NotesFile) {
        $changes = Format-ReleaseChanges (ReadText (RequirePath $NotesFile))
        if ($changes -match '(?i)-----BEGIN (?:[A-Z ]+ )?PRIVATE KEY-----|(?:ghp_|github_pat_|gho_)[A-Za-z0-9_]+|(?:password|passwd|token|secret)\s*[:=]\s*\S') {
            throw 'The notes appear to contain credentials.'
        }
    }
    if ($ValidateOnly) {
        $null = VersionedGradle $originalGradle $Version ([long]$currentCode + 1)
        Write-Host "Offline validation passed. Current: $current ($currentCode); requested: $Version."
        return
    }

    $null = Get-Command git
    $lockDirectory = Join-Path $PSScriptRoot 'app\build\release-tool'
    [IO.Directory]::CreateDirectory($lockDirectory) | Out-Null
    $releaseLock = [IO.File]::Open((Join-Path $lockDirectory 'active.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
    if (!(Test-Path -LiteralPath $config -PathType Leaf)) { throw 'Run release.ps1 -Setup with the existing key first.' }
    $profile = Import-Clixml -LiteralPath $config
    CheckProfile $profile
    if (@(Run git @('status','--porcelain') 'Check clean worktree').Count) { throw 'Commit or set aside existing work before a release.' }
    $branch = Run git @('branch','--show-current') 'Read current branch'
    if (-not $branch) { throw 'Run from a branch.' }
    $originPattern = '^(?:https://github\.com/|git@github\.com:|ssh://git@github\.com/)' + [regex]::Escape($repo) + '(?:\.git)?$'
    if ((Run git @('remote','get-url','origin') 'Check origin') -notmatch $originPattern -or
        (Run git @('remote','get-url','--push','origin') 'Check push destination') -notmatch $originPattern) {
        throw 'Origin and its push destination must be Heforgor/GYMNOTE.'
    }
    $null = Run $gh @('api','user','--silent') 'Check GitHub authentication'
    $branchRef = "refs/heads/$branch"
    $tagRef = "refs/tags/$tag"
    $legacyTagRef = "refs/tags/$Version"
    $refs = @(RemoteRefs)
    if ($refs.Count -ne 1 -or ($refs[0] -split '\s+')[1] -ne $branchRef) { throw 'Remote branch is missing or the tag already exists.' }
    $remoteHead = ($refs[0] -split '\s+')[0]
    $start = Run git @('rev-parse','HEAD') 'Read current commit'
    if ($remoteHead -ne $start) { throw 'Push or reconcile the branch before releasing: local HEAD must match origin.' }
    if (Run git @('ls-files','-v') 'Check Git index flags' | Where-Object { $_ -cmatch '^[a-zS] ' }) {
        throw 'Clear assume-unchanged and skip-worktree flags before releasing.'
    }
    RequireReleaseCI $start $branch
    $releaseTags = @(ReleaseTags)
    if ($tag -in $releaseTags -or $Version -in $releaseTags -or
        @(Run git @('tag','--list',$tag,$Version) 'Check local tags').Count) { throw 'A release or local tag already exists.' }
    foreach ($commit in @(Run git @('rev-list',"$remoteHead..$start") 'List outgoing commits')) {
        foreach ($path in @(Run git @('-c','core.quotePath=false','diff-tree','--root','-m','--no-commit-id','--no-renames','--diff-filter=ACMRT','--name-only','-r',$commit) 'Audit outgoing filenames')) {
            CheckOutgoingPath $path
        }
    }

    $work = Join-Path $PSScriptRoot "app\build\release-tool\$tag-$([guid]::NewGuid().ToString('N'))"
    [IO.Directory]::CreateDirectory($work) | Out-Null
    $referenceFiles = @($latest.assets | Where-Object { $_.name -in @("GYMNOTE-v$previousVersion.apk","GYMNOTE-$previousVersion.apk") })
    if ($referenceFiles.Count -ne 1) { throw 'Expected one published reference APK for the old version.' }
    $oldName = $referenceFiles[0].name
    $reference = Join-Path $work $oldName
    $null = Run $gh @('release','download',$previousTag,'--repo',$repo,'--pattern',$oldName,'--output',$reference) 'Download the published reference APK'
    foreach ($name in 'JAVA_HOME','ANDROID_HOME','ANDROID_SDK_ROOT') {
        $toolEnvironment[$name] = [Environment]::GetEnvironmentVariable($name,'Process')
    }
    $env:JAVA_HOME = $profile.JavaHome
    $env:ANDROID_HOME = $profile.SdkHome
    $env:ANDROID_SDK_ROOT = $profile.SdkHome
    $apksigner = Join-Path $profile.SdkHome 'build-tools\35.0.0\apksigner.bat'
    $aapt = Join-Path $profile.SdkHome 'build-tools\35.0.0\aapt.exe'
    $previous = ApkInfo $reference
    if ($previous.Package -ne $packageId -or $previous.Version -ne $previousVersion) { throw 'Published reference APK does not match its release.' }
    $code = [long][Math]::Max($currentCode,$previous.Code) + 1
    if ($code -gt 2100000000) { throw 'versionCode is outside the supported range.' }
    $newGradle = VersionedGradle $originalGradle $Version $code

    $originalFiles = @{}
    $expectedFiles = @{}
    $startedPublishing = $false
    try {
        $originalFiles[$gradlePath] = [IO.File]::ReadAllBytes($gradlePath)
        $expectedFiles[$gradlePath] = $newGradle
        WriteText $gradlePath $newGradle
        $apkName = "GYMNOTE-$tag.apk"
        $apk = Join-Path $work $apkName
        $fingerprint = TryBuildFingerprint $start $Version $code $previous.Signer
        $cached = $false
        if ($fingerprint) {
            $candidateDir = Join-Path $lockDirectory "cache/$fingerprint"
            $candidateApk = Join-Path $candidateDir $apkName
            $candidateHash = Join-Path $candidateDir 'apk.sha256'
            if ((Test-Path -LiteralPath $candidateApk -PathType Leaf) -and
                (Test-Path -LiteralPath $candidateHash -PathType Leaf)) {
                try {
                    $sha = FileHash $candidateApk
                    if ($sha -ne (ReadText $candidateHash).Trim()) { throw 'Cached APK hash mismatch.' }
                    $info = ApkInfo $candidateApk
                    $cached = $info.Package -eq $packageId -and $info.Version -eq $Version -and
                        $info.Code -eq $code -and $info.Signer -eq $previous.Signer
                } catch {
                    Write-Warning 'Cached candidate could not be verified. Building a new candidate.'
                }
            }
        }
        if ($cached) {
            Copy-Item -LiteralPath $candidateApk -Destination $apk
            if ((FileHash $apk) -ne $sha) { throw 'Cached APK changed while copying.' }
            Write-Host 'Reusing verified release candidate.'
        } else {
            $signing = @{
                GYMNOTE_SIGNING_STORE=$profile.KeyStore
                GYMNOTE_SIGNING_ALIAS=$profile.KeyCredential.UserName
                GYMNOTE_SIGNING_STORE_PASSWORD=$profile.StoreCredential.GetNetworkCredential().Password
                GYMNOTE_SIGNING_KEY_PASSWORD=$profile.KeyCredential.GetNetworkCredential().Password
            }
            $oldEnv = @{}
            try {
                foreach ($name in $signing.Keys) {
                    $oldEnv[$name] = [Environment]::GetEnvironmentVariable($name,'Process')
                    [Environment]::SetEnvironmentVariable($name,$signing[$name],'Process')
                }
                BuildSignedApk (Join-Path $work 'build.log')
            } finally {
                foreach ($name in $oldEnv.Keys) { [Environment]::SetEnvironmentVariable($name,$oldEnv[$name],'Process') }
                $signing.Clear()
                $oldEnv.Clear()
            }
            Copy-Item -LiteralPath 'app\build\outputs\apk\release\app-release.apk' -Destination $apk
            $info = ApkInfo $apk
            if ($info.Package -ne $packageId -or $info.Version -ne $Version -or $info.Code -ne $code -or $info.Signer -ne $previous.Signer) {
                throw 'APK package, version or signing certificate does not match the release plan.'
            }
            $sha = FileHash $apk
            if ($fingerprint -and (TryBuildFingerprint $start $Version $code $previous.Signer) -eq $fingerprint) {
                [IO.Directory]::CreateDirectory($candidateDir) | Out-Null
                Copy-Item -LiteralPath $apk -Destination $candidateApk
                WriteText $candidateHash $sha
            }
        }
        $finalApk = Join-Path $PSScriptRoot "app\release\$apkName"
        if (Test-Path -LiteralPath $finalApk) { throw 'The destination APK already exists.' }

        $header = [regex]::Match($changelog,'^# [^\r\n]+\r?\n(?:\r?\n)?')
        if (!$header.Success) { throw 'Unrecognized CHANGELOG header.' }
        $originalFiles[$changelogPath] = [IO.File]::ReadAllBytes($changelogPath)
        $originalFiles[$notesPath] = $null
        $history = $changelog.Substring($header.Length)
        $pending = [regex]::Match($history,'(?ms)\A## ' + [regex]::Escape($releaseHeadings[7]) + '[ \t]*\r?\n(.*?)(?=^## |\z)')
        $extra = ''
        if ($pending.Success) {
            $history = $history.Substring($pending.Length)
            $lines = @($pending.Groups[1].Value.Trim() -split '\r?\n' | Where-Object {
                $_.Trim() -and $_ -notin ($changes -split '\r?\n') -and $_ -notmatch '^\[.*\]\(release-notes/UNRELEASED\.md\)$'
            })
            if ($lines.Count) { $extra = $nl + ($lines -join $nl) }
        }
        $archive = $changes -replace '(?m)^## ', '### '
        $expectedFiles[$changelogPath] = $header.Value + "## $($releaseHeadings[7])$nl$nl## $tag$nl$nl$archive$extra$nl$nl" + $history
        $expectedFiles[$notesPath] = Format-ReleaseBody $changes $Version $code $packageId $sha
        WriteText $changelogPath $expectedFiles[$changelogPath]
        WriteText $notesPath $expectedFiles[$notesPath]
        $allowed = @('app/build.gradle.kts','CHANGELOG.md',"release-notes/$tag.md")
        CheckWorktree $allowed

        Write-Host "Release $tag ($code), package $packageId, destination $repo/$branch"
        Write-Host "Candidate verified. Certificate matches $previousTag ($($previous.Code)): $($info.Signer)"
        Write-Host "APK SHA-256: $sha"
        Write-Host "APK for on-device update and data-preservation verification: $apk"
        Write-Host "Files to commit: $($allowed -join ', ')"
        Write-Host "$nl$changes$nl"
        Write-Host "CI-verified source: $start"
        $approval = Read-Host "After testing the APK over the existing app on a device, type $tag to commit, push and publish"
        if ($approval -cne $tag) { Write-Host 'Approval not given. The candidate APK remains in the build directory.'; return }

        if ((Run git @('rev-parse','HEAD') 'Recheck local commit') -ne $start -or
            (Run git @('branch','--show-current') 'Recheck branch') -ne $branch -or
            @(Run git @('diff','--cached','--name-only') 'Recheck Git index').Count) { throw 'Git state changed during review.' }
        $confirmedLatest = Run $gh @('api',"repos/$repo/releases/latest") 'Recheck the published reference' | ConvertFrom-Json
        if ($confirmedLatest.tag_name -ne $previousTag -or $confirmedLatest.id -ne $latest.id) {
            throw 'The latest published release changed during review.'
        }
        $currentRefs = @(RemoteRefs)
        $confirmedTags = @(ReleaseTags)
        if ($currentRefs.Count -ne 1 -or $currentRefs[0] -ne $refs[0] -or $tag -in $confirmedTags -or
            $Version -in $confirmedTags -or @(Run git @('tag','--list',$tag,$Version) 'Recheck local tags').Count) { throw 'The remote branch, release or tag changed during review.' }
        CheckWorktree $allowed
        foreach ($path in $expectedFiles.Keys) {
            if ((ReadText $path) -cne $expectedFiles[$path]) { throw 'A reviewed source file changed.' }
        }
        if ((Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant() -ne $sha) { throw 'The reviewed APK changed.' }

        $startedPublishing = $true
        [IO.Directory]::CreateDirectory((Split-Path -Parent $finalApk)) | Out-Null
        [IO.File]::Copy($apk,$finalApk,$false)
        Run git (@('add','--') + $allowed) 'Stage release files'
        Run git (@('commit','-m',"Release GYMNOTE $tag",'--') + $allowed) 'Commit release files'
        $commit = Run git @('rev-parse','HEAD') 'Read release commit'
        $checksumFile = Join-Path $work 'SHA256SUMS'
        $infoFile = Join-Path $work 'release-info.json'
        WriteText $checksumFile ("$sha  $apkName" + [char]10)
        WriteText $infoFile (@{applicationId=$packageId;versionName=$Version;versionCode=$code;signerSha256=$info.Signer;commit=$commit} | ConvertTo-Json)
        Run git @('tag',$tag,$commit) 'Create release tag'
        Run git @('push','--atomic','origin',('HEAD:'+$branchRef),('{0}:{0}' -f $tagRef)) 'Push commit and tag'
        Run $gh @('release','create',$tag,$finalApk,$checksumFile,$infoFile,'--repo',$repo,'--verify-tag','--draft','--title',"GYMNOTE $tag",'--notes-file',$notesPath) 'Create and upload GitHub draft'
        $draft = Run $gh @('release','view',$tag,'--repo',$repo,'--json','isDraft,assets') 'Verify uploaded draft' | ConvertFrom-Json
        foreach ($asset in @($apkName,'SHA256SUMS','release-info.json')) {
            if (@($draft.assets | Where-Object { $_.name -eq $asset -and $_.size -gt 0 }).Count -ne 1) { throw "Missing release asset: $asset" }
        }
        if (!$draft.isDraft) { throw 'The release is no longer a draft; inspect GitHub.' }
        $uploaded = @($draft.assets | Where-Object { $_.name -eq $apkName })[0]
        if ($uploaded.size -ne (Get-Item -LiteralPath $finalApk).Length) {
            throw 'Uploaded APK size does not match the verified local file.'
        }
        Run $gh @('release','edit',$tag,'--repo',$repo,'--draft=false','--latest') 'Publish GitHub release'
        Write-Host "Published: https://github.com/$repo/releases/tag/$tag"
        Write-Host "APK: $finalApk"
        CheckWorktree @()
        Update-PublishedReleaseNotes $tag $code
        Write-Host 'Release documentation cleanup is ready in the working tree.'
    } catch {
        if ($startedPublishing) { Write-Warning "Check the commit, tag and draft before retrying. Candidate and supporting files: $work" }
        throw
    } finally {
        if (!$startedPublishing) {
            foreach ($path in $originalFiles.Keys) {
                if ($expectedFiles.ContainsKey($path) -and (Test-Path -LiteralPath $path) -and (ReadText $path) -cne $expectedFiles[$path]) {
                    Write-Warning "Preserved a file edited during the release: $path"
                    continue
                }
                if ($null -eq $originalFiles[$path]) {
                    if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path }
                } else {
                    [IO.File]::WriteAllBytes($path,$originalFiles[$path])
                }
            }
        }
    }
} finally {
    foreach ($name in $toolEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name,$toolEnvironment[$name],'Process')
    }
    if ($null -ne $releaseLock) { $releaseLock.Dispose() }
    Pop-Location
}
