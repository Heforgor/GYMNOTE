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

## GitHub Releases 게시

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

3. 새 버전은 `app/build.gradle.kts`의 `versionName`과 더 큰 `versionCode`, `release-notes/v<버전>.md`의 한국어 변경 사항으로 준비한다. 이번 배포는 `v1.0.0`과 versionCode 22다. 오류 수정 버전은 1.0.1, 1.0.2 순으로 관리한다.
4. **Actions → Publish signed APK → Run workflow**에서 `main`과 Gradle 버전에 맞는 태그를 선택한다. 정식 버전의 `verified_on_device`는 해당 정식 서명의 기기 검증을 마친 뒤에만 선택한다. 워크플로는 로컬 검증과 에뮬레이터 회귀를 통과하면 서명하고, 인증서와 버전을 검증한 뒤 태그 및 APK를 게시한다. 후보는 사전 출시로, 정식 버전은 Latest로 표시한다.
5. 저장소의 **Releases → 해당 버전 → Assets → GYMNOTE-버전.apk**를 누른다. APK, SHA-256 확인 파일, 버전·서명 정보 파일을 함께 제공하며 이전 태그와 APK를 보존한다. 앱에서는 **메뉴 → 설정 → 앱 정보 → GitHub 릴리스 열기**로 이동할 수 있다. [GitHub Releases](https://github.com/Heforgor/GYMNOTE/releases)
