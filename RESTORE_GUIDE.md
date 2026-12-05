# GYMNOTE Windows 초기화 및 복원 가이드

이 문서는 PC 초기화 후 GYMNOTE 개발과 기존 서명으로 출시를 이어가기 위한 안내다. 작성 시점에 확인한 기준은 `1.0.1` / versionCode `23` / applicationId `com.heforgor.gymnote` / Room 스키마 `5`다. 실제 복원 시점의 버전과 브랜치는 [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md)와 `app/build.gradle.kts`에서 확인한다.

## 1. 초기화 전 USB 백업

USB 경로는 예시다. 서명 키와 개인 백업은 암호화된 USB 또는 암호화된 저장 공간에 보관한다.

| 항목 | 원본과 백업 위치 예시 |
| --- | --- |
| 개발 저장소 | `C:\Users\user\GYMNOTE` → `E:\GYMNOTE-Recovery\project\GYMNOTE`. 숨김 `.git`과 현재 작업 트리를 함께 보관한다. 아직 커밋·푸시하지 않은 코드와 새 파일도 확인한다. |
| 기존 정식 서명 키 | PC에서 실제로 사용하는 `gymnote-release.jks` → `E:\GYMNOTE-Recovery\private\gymnote-release.jks`. 실제 원본 경로는 이전 서명 설정을 기준으로 확인한다. |
| 정식 APK 및 검증 자료 | `app\release\GYMNOTE-v1.0.1.apk` 또는 GitHub 출시 자산 → `E:\GYMNOTE-Recovery\releases\`. 보유한 `SHA256SUMS`와 `release-info.json`도 같이 보관한다. |
| 휴대폰 데이터 백업 | GYMNOTE의 **메뉴 → 백업·복원, 가져오기·내보내기**에서 최신 ZIP을 내보내 `E:\GYMNOTE-Recovery\private\backups\`에 복사한다. 운동·루틴·신체 기록·메모·설정 등은 PC 소스와 별도로 보관한다. |
| 별도로 가져온 자료 | 다시 설치할 권한이 있는 원본 운동 미디어 ZIP과 개인적으로 보관할 CSV를 `E:\GYMNOTE-Recovery\private\`에 따로 보관한다. |

- 프로젝트 복사본에서 `.git`, `app/src`, `app/schemas`, `gradlew.bat`, `gradle/wrapper`, `release.ps1`, `release-notes/`와 이 문서가 있는지 확인한다. `app/build`, `.gradle`, `.kotlin` 같은 캐시는 다시 생성된다. 보관할 APK는 캐시 밖에 복사한다.
- 키스토어를 열 때 필요한 기존 별칭과 암호는 개인 비밀번호 관리자에서 확인할 수 있게 준비한다. GitHub 계정의 2단계 인증 복구 수단과, Drive 백업을 쓰는 경우 해당 Google 계정 접근도 미리 확인한다.
- `%LOCALAPPDATA%\GYMNOTE\release-profile.xml`의 자격 증명은 Windows DPAPI에 묶여 있다. 초기화 후에는 기존 키로 프로필을 다시 만든다. GitHub 토큰, 로컬 인증 설정, 키를 담은 파일은 프로젝트나 GitHub에 추가하지 않는다.
- USB에서 프로젝트와 키 파일이 읽히는지 확인하고, 최신 휴대폰 ZIP은 앱의 복원 미리보기에서 날짜와 기록 개수를 확인한다. CSV는 전체 복원용 ZIP을 대신할 수 없다. [백업 구조와 복원](BACKUP.md)

## 2. 개발 도구 재설치

1. Windows용 Android Studio를 설치하고 초기 설정 마법사를 완료한다. [Android Studio 설치 안내](https://developer.android.com/studio/install)
2. JDK 21을 설치한다. Android Studio의 **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK**에서 JDK 21을 내려받거나 설치한 경로를 지정한다. 새 PC의 JDK 경로를 이후 `release.ps1 -Setup`에 입력한다. 일반 Gradle 명령을 터미널에서 실행할 때도 `JAVA_HOME`은 같은 JDK 21을 가리키도록 설정한다. [Temurin JDK 21](https://adoptium.net/temurin/releases/?version=21)
3. **Tools → SDK Manager**의 **SDK Platforms**에서 **Android 15 / API 35**를 설치한다. **SDK Tools → Show Package Details**에서 **Android SDK Build-Tools 35.0.0**을 선택하고 **Android SDK Platform-Tools**도 설치한다. SDK 경로는 보통 `%LOCALAPPDATA%\Android\Sdk`이며 SDK Manager 상단에서 확인할 수 있다. 에뮬레이터를 사용할 때만 Android Emulator와 필요한 시스템 이미지를 설치한다. [Android SDK 관리 안내](https://developer.android.com/tools/sdkmanager)
4. Git for Windows와 GitHub CLI를 설치한다. 설치 뒤 새 PowerShell 창을 열고, 비공개 `Heforgor/GYMNOTE` 저장소에 접근할 수 있는 기존 계정으로 로그인한다. 출시를 이어가려면 해당 저장소에 쓰기 권한이 있어야 한다. [Git for Windows](https://git-scm.com/install/windows) · [GitHub CLI 설치](https://github.com/cli/cli#installation)

```powershell
winget install --id Git.Git --exact --source winget
winget install --id GitHub.cli --exact --source winget
```

```powershell
git --version
gh --version
gh auth login --hostname github.com --web
gh auth status --hostname github.com
gh auth setup-git
```

## 3. 프로젝트와 기존 서명 키 복원

1. **USB에 전체 저장소를 보관한 경우**, `.git`을 포함한 `GYMNOTE` 폴더를 새 개발 위치에 복사한다. Android Studio에서 열기 전에 해당 폴더에서 `git status --short --branch`와 `git remote -v`로 로컬 작업과 원격 `Heforgor/GYMNOTE`를 확인한다. USB에만 남아 있던 수정분을 먼저 살핀다.
2. **원격 저장소에서 다시 시작하는 경우**, 새 빈 개발 위치에서 아래 명령을 실행한다. `codex/gymnote-android`는 작성 시점의 작업 브랜치다. 복원할 브랜치가 다르면 실제 브랜치를 지정한다. 원격 복제본에는 USB에만 있던 작업이 포함되지 않으므로 필요한 수정분은 따로 옮긴다.

   ```powershell
   gh repo clone Heforgor/GYMNOTE
   Set-Location GYMNOTE
   git switch codex/gymnote-android
   ```

3. Android Studio의 **File → Open**에서 `GYMNOTE` 루트를 열고 JDK 21과 SDK 경로를 확인한다. 이전 `local.properties`의 `sdk.dir`이 새 PC와 다르면 Android Studio에서 SDK를 다시 지정한다. 프로젝트에 포함된 Gradle Wrapper와 기존 Gradle·AGP 설정을 사용한다.
4. USB에서 **기존** `gymnote-release.jks`를 저장소 밖 개인 폴더로 복원한다. 예를 들어 `%USERPROFILE%\Private\GYMNOTE\gymnote-release.jks`를 사용할 수 있다. 덮어쓰기 업데이트에는 기존 패키지명과 동일한 인증서가 필요하므로 새 키를 생성하지 않는다. 기존 APK는 [GitHub Releases](https://github.com/Heforgor/GYMNOTE/releases)에서도 받을 수 있다.
5. 휴대폰도 복원해야 한다면, 먼저 기존 앱의 데이터 ZIP과 사용 권한이 있는 운동 미디어 원본을 확보한다. 정식 서명 APK를 사용하고 백업·복원 미리보기로 복원 대상을 확인한다. PC만 초기화했다면 휴대폰의 기존 앱은 그대로 사용할 수 있다. [앱 설치 및 업데이트 검증](RELEASE_GUIDE.md) · [백업과 복원](BACKUP.md)

## 4. 출시 자동화 다시 설정

프로젝트 루트에서 다음 명령을 실행한다. 화면에서 새 PC의 JDK 21·SDK 경로, 복원한 기존 키스토어의 경로와 기존 별칭을 입력한다. 암호는 로컬 PowerShell의 숨김 입력란에만 입력한다.

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\release.ps1 -Setup
```

스크립트가 새 Windows 계정용 암호화 서명 프로필을 만든다. 현재 버전보다 높은 값으로 오프라인 검증을 할 수 있다. 아래 예시는 현재 버전이 `1.0.1`일 때 사용한다. 버전 파일 변경이나 APK 빌드, 커밋, 푸시, 게시는 발생하지 않는다.

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\release.ps1 -ValidateOnly -Version 1.0.2
```

실제 출시를 요청받으면 변경점 목록을 준비하고 [RELEASE_GUIDE.md](RELEASE_GUIDE.md)의 출시 명령을 사용한다. 스크립트는 이전 GitHub APK와 서명 인증서를 비교한다. 후보 APK를 기존 앱 위에 설치해 데이터를 확인한 뒤 게시를 승인한다.

## 5. 기존 작업과 새 Codex 채팅 이어가기

프로젝트 루트를 열고 현재 브랜치와 `git status --short --branch` 결과를 확인한다. 로컬 수정이 있으면 이전 작업의 일부로 보존하고, [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md)의 다음 작업부터 이어간다.

새 Codex 채팅에서는 다음 순서로 읽도록 안내한다.

1. [AGENTS.md](AGENTS.md) — 개발 규칙, 사용자 데이터 보호, 개발·출시 절차.
2. [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) — 현재 버전, 완료·미완료 작업과 다음 단계.
3. [TEST_CHECKLIST.md](TEST_CHECKLIST.md) — 실제로 확인한 결과와 아직 확인할 항목.
4. [RELEASE_GUIDE.md](RELEASE_GUIDE.md)와 [release.ps1](release.ps1) — 출시와 서명 환경 작업이 있을 때.
5. [CHANGELOG.md](CHANGELOG.md)와 [release-notes/](release-notes/) — 새 버전의 변경점을 정리할 때. 데이터 복원 작업은 [BACKUP.md](BACKUP.md)도 읽는다.

새 채팅 예시

> GYMNOTE 프로젝트 루트를 열었습니다. AGENTS.md, DEVELOPMENT_STATUS.md, TEST_CHECKLIST.md를 먼저 읽고 현재 브랜치와 로컬 변경을 보존한 채 다음 작업부터 이어가 주세요. 출시 작업이면 RELEASE_GUIDE.md와 release.ps1을 사용해 주세요.
