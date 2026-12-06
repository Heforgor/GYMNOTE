# GYMNOTE 설치, 검증 및 릴리스

## Windows에서 열기

1. Android Studio를 설치하고 GitHub의 비공개 저장소에 접근 가능한 Git 계정으로 프로젝트를 복제한다. [Android Studio](https://developer.android.com/studio) · [GYMNOTE 저장소](https://github.com/Heforgor/GYMNOTE)
2. Android Studio의 **File → Open**에서 `GYMNOTE` 폴더를 연다. **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK**에서 JDK 21을 지정하고 프로젝트에 저장된 Gradle Wrapper를 사용한다.
3. **Tools → SDK Manager**의 **SDK Platforms**에서 Android 15(API 35), **SDK Tools**에서 Android SDK Build-Tools 35.0.0, Android SDK Platform-Tools, Android Emulator를 설치한다.
4. **Tools → Device Manager → Create Device**에서 Android 14(API 34) Google APIs 이미지를 선택한다. 기본 앱 `app` 구성을 선택하고 **Run**을 누른다. 프로젝트의 최소 지원 버전은 Android 8.0(API 26)이다.

PowerShell에서 같은 개발 빌드를 실행하는 명령이다.

```powershell
git clone https://github.com/Heforgor/GYMNOTE.git
cd GYMNOTE
git switch --track origin/codex/gymnote-android
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

색상과 글꼴 및 글자 크기는 `app/src/main/java/com/gymnote/app/ui/Theme.kt`의 `GymTheme`에서 관리한다. 공통 제목 높이, 버튼 크기·모서리·안쪽 여백, 선택 행 여백은 같은 파일의 `GymDesign`에서 관리한다.

## 개발 APK 및 테스트 확인

1. 비공개 저장소에 로그인한 뒤 **Actions → Android APK → 대상 실행**으로 이동한다. 실행의 **Summary → Artifacts → GYMNOTE-debug**에서 ZIP을 내려받는다. ZIP을 풀고 `app-debug.apk`를 선택한다. [Android APK 실행 목록](https://github.com/Heforgor/GYMNOTE/actions/workflows/android.yml)
2. 필요하면 PowerShell에서 `Get-FileHash .\app-debug.apk -Algorithm SHA256`을 실행해 ZIP의 `SHA256SUMS`와 비교한다.
3. 실행 화면의 **build**, **instrumented** 작업과 **Android-instrumented-reports**를 확인한다. 전체 회귀를 다시 시작해야 할 때만 **Run workflow → 대상 브랜치 → verify_debug_upgrade**를 선택한다. 작업 결과는 실행 화면에서 확인한다.
4. 실기기에서 기존 앱을 덮어쓸 때 Android는 패키지명과 서명 인증서가 같은 APK만 허용한다. Actions의 개발키와 PC의 개발키, 정식 키는 각각 다를 수 있다. 서명이 다르면 앱을 지우기 전에 **메뉴 → 백업·복원, 가져오기·내보내기**에서 ZIP을 기기 밖으로 저장하고 복원 미리보기로 내용과 개수를 확인한다. 기기에서 가져온 운동 미디어는 별도이므로 사용 권한이 있는 원본 ZIP도 보관한다.

## 정식 키 생성과 로컬 서명

1. 사용자 PC의 Android Studio에서 **Build → Generate Signed App Bundle or APK → APK → Create new**를 선택한다. Git 밖의 개인 폴더에 키스토어를 만든다. 키 파일, 키 별칭과 비밀번호는 본인이 관리하며 암호화된 별도 백업을 만든다.
2. 같은 메뉴에서 키스토어를 고르고 `release` 빌드와 APK 서명을 선택한다. 기존 정식 APK의 업데이트에는 계속 같은 키를 사용한다. 정식 패키지명은 `com.heforgor.gymnote`이다.
3. APK가 생성되면 Android SDK Build-Tools의 서명 검사기를 실행한다. 출력의 SHA-256은 릴리스 검증에, SHA-1은 Google Cloud OAuth에 사용한다. 어느 값도 키 파일이나 비밀번호를 대신하지 않는다. [Android 앱 서명 문서](https://developer.android.com/studio/publish/app-signing)

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
& "$sdk\build-tools\35.0.0\apksigner.bat" verify --print-certs "C:\path\GYMNOTE-release.apk"
adb install -r "C:\path\GYMNOTE-release.apk"
```

## 실기기 필수 확인

- 첫 화면과 4개 탭이 열리는지 확인한다. 비행기 모드에서 루틴을 시작해 세트를 완료하고 앱을 닫았다 열어 기록을 확인한다.
- 휴식 타이머를 켜고 화면 잠금, 알림 권한 허용·거부, 소리·진동·사용자 음성, 이어폰 출력을 확인한다.
- 권한 있는 미디어 ZIP을 가져오고 인터넷 연결을 끈 상태에서 대표 종목 GIF를 재생한다. 메모와 사진, 루틴과 설정을 포함한 ZIP을 외부 폴더에 저장하고 복원 미리보기로 확인한다.
- 새 패키지명과 같은 서명으로 빌드한 이전 테스트 APK에서 운동 기록, 루틴, 신체 기록, 설정, 가져온 미디어를 준비한 뒤 `adb install -r`로 v1.0.0 APK를 설치한다. 기록과 첨부를 다시 연다. 실기기 결과는 OS 버전, APK 버전과 함께 `TEST_CHECKLIST.md`에 남긴다.

## Google Drive 연결

1. Google Cloud Console에서 본인이 관리하는 프로젝트를 선택한다. **APIs & Services → Library → Google Drive API → Enable**을 누른다. [Drive API 라이브러리](https://console.cloud.google.com/apis/library/drive.googleapis.com)
2. **Google Auth Platform → Branding / Audience**에서 앱 표시 정보와 대상을 설정한다. 외부 앱을 테스트 상태로 유지한다면 **Audience → Test users**에서 본인이 로그인할 계정을 추가한다. [Google Auth Platform](https://console.cloud.google.com/auth/overview)
3. **Clients → Create client → Android**에서 package name에 `com.heforgor.gymnote`, SHA-1에 실제 설치할 APK의 서명 인증서 SHA-1을 입력한다. 개발키 APK와 정식 키 APK를 모두 테스트할 경우 새 패키지명으로 SHA-1별 Android 클라이언트를 등록한다. 이전 패키지명으로 등록한 OAuth 클라이언트는 새 APK에 적용되지 않는다.
4. 설치한 앱에서 **메뉴 → 백업·복원, 가져오기·내보내기 → Google Drive 연결**을 누른다. Google 권한 화면에서 백업 계정을 선택하고 동의한다. 앱은 `drive.file` 범위를 요청한다.
5. **Drive 백업 폴더 선택**에서 연결된 계정에 앱이 만든 폴더를 선택하거나 새로 만든다. 백업을 한 번 저장하고 **Drive 백업 이력**에서 파일과 복원 미리보기를 확인한다. 자동 백업, Wi-Fi 조건, 권한 거부 또는 계정 변경 시 로컬 기록 접근도 확인한다.

## Windows 출시 자동화

`release.ps1`은 현재 브랜치의 작업 트리가 깨끗할 때 실행한다. 코드와 자동화 스크립트 변경은 먼저 검토해 커밋하고, 현재 브랜치의 HEAD는 `origin`의 같은 브랜치와 일치해야 한다.

### 최초 한 번 설정

1. Windows에 GitHub CLI(`gh`)를 설치하고 `gh auth login --hostname github.com --web`으로 저장소에 쓰기 권한이 있는 기존 계정에 로그인한다.
2. 프로젝트 루트에서 `.\release.ps1 -Setup`을 실행한다. Android Studio가 쓰는 기존 JDK 21 경로, Android SDK 경로, 저장소 밖의 기존 `gymnote-release.jks`, 기존 별칭과 비밀번호를 입력한다. 비밀번호는 화면에 표시되지 않는다. 스크립트는 Windows PowerShell의 DPAPI로 보호한 자격 증명을 `%LOCALAPPDATA%\GYMNOTE\release-profile.xml`에 저장한다. 같은 PC의 같은 Windows 계정에서 재사용하며, 키 파일과 비밀번호를 GitHub에 올릴 필요가 없다.
3. PC 또는 Windows 계정이 변경되거나 기존 경로와 자격 증명이 바뀌면 `-Setup`을 다시 실행한다. 다음 출시부터는 자동 실행 권한을 포괄적으로 허용하지 않고 이 스크립트만 사용한다.

### 버전 출시

```powershell
.\release.ps1 -ValidateOnly -Version 1.0.3
.\release.ps1
.\release.ps1 -Version 1.0.3 -NotesFile C:\path\gymnote-changes.md
```

Windows PowerShell의 기본 실행 정책이 로컬 스크립트를 차단하면, 해당 실행에만 `powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\release.ps1`을 사용하고 위 매개변수를 뒤에 붙인다. 시스템 정책이나 사용자 실행 정책을 변경하지 않는다.

`-ValidateOnly`는 버전을 명시해 로컬 버전과 문서만 검사한다. 인수 없이 실행하면 GitHub 최신 정식 버전의 마지막 숫자를 1 올리고 `release-notes/UNRELEASED.md`를 사용한다. `-Version`과 `-NotesFile`로 직접 지정할 수 있다. versionCode는 로컬과 이전 정식 APK의 값 중 큰 값에서 1 올린다.

노트 원본에는 `## 업데이트 요약`, `## 주요 기능 추가`, `## 기능 개선`, `## 디자인 및 UI 개선`, `## 오류 수정` 중 해당하는 항목만 작성한다. 중복 변경사항은 합친다. 제목은 GitHub 상단에 `GYMNOTE v<버전>`으로 표시되고, 본문 끝에 버전 정보와 검증한 APK SHA-256이 추가된다.

스크립트는 APK 준비 전에 로컬 HEAD와 원격 브랜치가 같은 커밋인지 확인한다. 해당 커밋의 최신 Android APK 실행과 `build`, `instrumented` 작업이 모두 성공해야 진행한다. 실패·진행 중·결과 없음이면 APK 준비 전에 중단하고, 원인은 별도 작업으로 처리한다.

동일한 빌드 입력과 SHA-256·서명·패키지·버전을 확인한 후보는 재사용한다. 로컬 캐시는 `app/build/release-tool/cache`에 있다. 조회할 수 있는 후보가 없거나 빌드 입력을 확인할 수 없으면 `:app:assembleRelease`를 한 번 실행한다. 검증된 CI의 디버그 컴파일을 별도로 반복하지 않는다. 정상 실행은 요약과 경로를 출력하고 실패 시 해당 작업 폴더의 `build.log` 경로와 마지막 로그를 표시한다.

 직전 GitHub APK를 직접 받아 서명 인증서와 패키지를 비교하고 새 APK 버전과 SHA-256을 확인한다. 기존 `1.0.1`처럼 `v`가 없는 태그도 비교와 중복 검사에 포함한다. 새 태그는 `v<버전>` 형식으로 만든다.

요약에 나온 후보 APK를 실기기에서 기존 앱 위에 설치해 데이터를 확인한 뒤 표시된 태그를 한 번 입력한다. 승인 후 스크립트가 출시 파일만 커밋하고, 현재 브랜치와 태그를 푸시하며, APK와 `SHA256SUMS`, `release-info.json`이 첨부된 GitHub Release를 Latest로 게시한다. 최종 APK는 `app/release/GYMNOTE-v<버전>.apk`에 저장된다. Obtainium에서는 기존 저장소 주소와 GitHub 접근 설정을 그대로 사용한다.

Windows 스크립트는 정식 게시 성공 후 README의 `정식 출시 …` 한 줄에서 버전 번호, versionCode, 출시 노트 링크와 GitHub 릴리스 링크만 갱신하고, 로컬에서 이전 버전 노트를 제거하고 `UNRELEASED.md`를 초기화한다. 변경 이력은 CHANGELOG와 Git 이력에 남는다. 정리 결과는 작업 트리에 남으며 커밋·푸시는 별도 승인 후 진행한다. Actions 대안으로 게시할 때는 게시 성공을 확인한 뒤 같은 범위의 문서 정리를 적용한다. README 출시 정보 줄이 없거나 동일 형식의 줄이 여러 개면 Windows 스크립트는 문서 정리를 중단한다. README의 나머지 내용과 서식은 사용자가 관리한다.

승인하지 않거나 검증에 실패하면 스크립트가 적용한 버전·문서 변경을 되돌린다. 승인 이후 네트워크 또는 게시 오류가 나면 Git 커밋, 원격 태그와 GitHub 초안의 상태를 확인하고 같은 태그에서 이어간다. 이미 게시된 릴리스나 기존 APK는 삭제하지 않는다. 민감한 파일명 검사는 보조 장치다. 승인 전 푸시될 커밋에 개인 데이터, 키 또는 자격 증명이 포함되지 않았는지 확인한다.

## GitHub Releases 게시 대안

1. 개발 브랜치의 전체 Actions 결과와 실기기 체크리스트를 확인한다. 승인한 커밋을 `main`으로 병합한다. 저장소의 비공개 설정을 유지한다.
2. 자동 서명을 쓰려면 **Settings → Environments → New environment**에서 `production-release`를 만들고 배포 브랜치를 `main`으로 제한한다. 가능한 경우 승인 규칙을 켠다. 환경에 아래 시크릿을 추가한다. 키를 GitHub에 보관하지 않으려면 로컬에서 계속 서명하고 필수 테스트와 실기기 확인 뒤 사용자가 직접 릴리스 파일을 올린다. [저장소 환경 설정](https://github.com/Heforgor/GYMNOTE/settings/environments)

   | 환경 설정 이름 | 값 |
   |---|---|
   | `GYMNOTE_SIGNING_STORE_B64` | 키스토어 원본 파일의 Base64 |
   | `GYMNOTE_SIGNING_STORE_PASSWORD` | 키스토어 비밀번호 |
   | `GYMNOTE_SIGNING_KEY_PASSWORD` | 키 비밀번호 |
   | `GYMNOTE_SIGNING_ALIAS` | 키 별칭 |
   | 환경 변수 `GYMNOTE_SIGNING_CERT_SHA256` | 승인한 정식 서명 인증서의 SHA-256 |

   로그인된 사용자 PC의 GitHub CLI에서 파일 값을 출력하지 않고 올릴 수 있다.

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("C:\path\gymnote-release.p12")) |
     gh secret set GYMNOTE_SIGNING_STORE_B64 -R Heforgor/GYMNOTE --env production-release
   ```

3. 새 버전은 `app/build.gradle.kts`의 `versionName`과 더 큰 `versionCode`, `release-notes/v<버전>.md`의 섹션별 한국어 변경 사항으로 준비한다. Actions용 입력에는 APK 해시와 버전 정보 섹션을 생략한다. 서명된 APK에서 이를 채운다. 대상 버전은 이전 출시 버전보다 높아야 한다. GitHub Actions를 사용하려면 이전 릴리스의 패키지·서명 정보가 담긴 `release-info.json`도 확인한다.
4. **Actions → Publish signed APK → Run workflow**에서 `main`과 Gradle 버전에 맞는 태그를 선택한다. 정식 버전의 `verified_on_device`는 해당 정식 서명의 기기 검증을 마친 뒤에만 선택한다. 워크플로는 로컬 검증과 에뮬레이터 회귀를 통과하면 서명하고, 인증서와 버전을 검증한 뒤 태그 및 APK를 게시한다. 후보는 사전 출시로, 정식 버전은 Latest로 표시한다.
5. 저장소의 **Releases → 해당 버전 → Assets → GYMNOTE-버전.apk**를 누른다. APK, SHA-256 확인 파일, 버전·서명 정보 파일을 함께 제공하며 이전 태그와 APK를 보존한다. 앱에서는 **메뉴 → 설정 → 앱 정보 → GitHub 릴리스 열기**로 이동할 수 있다. [GitHub Releases](https://github.com/Heforgor/GYMNOTE/releases)
