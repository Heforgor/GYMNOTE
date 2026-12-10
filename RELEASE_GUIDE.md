# GYMNOTE 출시 자동화 및 오류 복구

일반 출시는 Windows Terminal에서 `release.ps1`로 진행한다. 평소 명령어와 실행 순서는 [COMMAND_GUIDE.md](COMMAND_GUIDE.md), 실기기 검증은 [TEST_CHECKLIST.md](TEST_CHECKLIST.md), Drive 인증은 [BACKUP.md](BACKUP.md)를 따른다. 이 문서는 최초 설정·출시 조건·예외 복구용이다.

## 1. 최초 설정 또는 PC 변경
- Android Studio Gradle JDK 및 JAVA_HOME: JDK 21. 프로젝트 Gradle Wrapper, SDK API 35, Build-Tools 35.0.0 사용. 최소 Android API 26.
- GitHub CLI 설치 후 `gh auth login --hostname github.com --web`으로 기존 저장소 쓰기 권한이 있는 계정에 로그인한다.
- 프로젝트 루트에서 `powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\release.ps1 -Setup`을 실행한다. 기존 JDK·SDK 경로, 저장소 밖의 기존 키스토어·별칭·암호를 등록한다.
- `%LOCALAPPDATA%\GYMNOTE\release-profile.xml`은 Windows DPAPI로 보호되며 같은 PC·계정에서 재사용한다. PC·계정·경로·자격 증명 변경 시만 다시 설정한다. 실제 키·암호·토큰을 문서·로그·Git에 남기지 않고 기존 키를 안전하게 별도 백업한다. 시스템 실행 정책은 변경하지 않는다.

## 2. 출시 조건과 자동화 동작
- 깨끗한 작업 트리, 로컬 HEAD와 원격 브랜치 일치, 해당 커밋의 최신 Android CI `build`·`instrumented` 모두 성공이 필수다. 실패·진행 중·결과 없음이면 APK 준비를 중단한다.
- 버전 생략 시 최신 정식 버전의 패치 번호 +1. `versionCode`는 로컬과 직전 정식 APK 중 큰 값 +1. 이미 게시된 버전은 덮어쓰지 않는다. `-Version`으로 명시 가능하며 `-ValidateOnly -Version <버전>`은 로컬 버전·문서 검증용이다.
- `release-notes/UNRELEASED.md`를 기본 출시 노트로 사용한다. `-NotesFile`로 지정 가능하다. 섹션은 업데이트 요약/주요 기능 추가/기능 개선/디자인 및 UI 개선/오류 수정 중 필요한 것만 사용하고 중복은 합친다. 버전·APK SHA-256은 스크립트에서 추가한다.
- 캐시(`app/build/release-tool/cache`)에서 빌드 입력·해시·서명·패키지·버전이 일치하는 후보를 재사용한다. 없으면 `:app:assembleRelease`를 한 번 실행한다. CI로 검증한 디버그 컴파일을 반복하지 않는다.
- 이전 정식 APK와 패키지(`com.heforgor.gymnote`)·서명 인증서 SHA-256이 같고 versionCode가 증가해야 한다. APK 파일 SHA-256과 인증서 지문은 구분한다. 이전 태그의 `v` 유무 모두 검사하고 새 태그는 `v<버전>`으로 만든다.
- 후보 APK를 사용자가 기존 앱 위에 설치하여 데이터·기능 보존을 확인한 뒤 표시된 태그를 입력해 최종 승인한다. 승인 후에만 출시 파일 커밋·브랜치 및 태그 푸시·GitHub Latest 게시를 수행한다. 최종 APK: `app/release/GYMNOTE-v<버전>.apk`. 첨부: APK, `SHA256SUMS`, `release-info.json`. Obtainium의 기존 저장소 설정을 유지한다.
- 게시 성공 후 README의 `정식 출시 …` 한 줄(버전, versionCode, 노트 링크, GitHub 링크)만 갱신하고 이전 로컬 출시 노트를 정리하며 `UNRELEASED.md`를 초기화한다. README 대상 줄 누락·중복 시 문서 정리를 중단한다. 나머지 README는 보존하며 후속 정리 커밋·푸시는 별도 승인 대상이다. 이력은 CHANGELOG와 Git에서 확인한다.

## 3. 오류 대응
| 상황 | 대응 |
|---|---|
| 작업 트리 변경·원격 불일치 | 변경사항 검토 및 사용자 커밋·푸시 후 재확인 |
| CI 실패·누락·진행 중 | [Actions](https://github.com/Heforgor/GYMNOTE/actions)에서 실제 실패 로그 확인, 관련 오류만 수정·재검증 |
| JDK·SDK·프로필 오류 | 기존 설정 및 경로 확인, 필요한 경우만 `-Setup` 재실행 |
| 빌드 실패 | 스크립트가 출력한 작업 폴더의 `build.log` 확인, 원인 해결 후 재실행 |
| 서명·패키지·버전 불일치 | 출시 중단. 기존 정식 키·패키지·직전 버전 확인. 새 키나 디버그 키로 대체 금지 |
| 승인 취소·검증 실패 | 문서상 스크립트의 버전·문서 변경 복원 동작을 확인. 사용자 기존 변경 보존 |
| 승인 후 네트워크·게시 오류 | Git 커밋·원격 태그·GitHub 초안 상태 확인 후 같은 태그에서 이어가기. 이미 게시된 릴리스·APK 삭제 금지 |

서명이 다른 APK를 설치하기 위해 기존 앱을 먼저 삭제하지 않는다. 필요한 경우 외부 ZIP 백업 및 복원 미리보기와 기기 미디어 원본 ZIP을 확인한 뒤 사용자 승인 하에 처리한다. 민감 파일명 검사는 보조 수단이며 푸시 전 개인 데이터·키·자격 증명 포함 여부를 확인한다.

## 4. 비상 수동 서명·검증 (별도 승인 시)
자동 출시가 기본이다. 수동 작업이 필요한 경우에만 기존 `approvedRelease` 설정과 아래 사용자 환경변수를 사용한다. 실제 값은 출력하지 않는다.
- `GYMNOTE_SIGNING_STORE`, `GYMNOTE_SIGNING_STORE_PASSWORD`, `GYMNOTE_SIGNING_ALIAS`, `GYMNOTE_SIGNING_KEY_PASSWORD`

```powershell
.\gradlew.bat :app:assembleRelease -PgymnoteSignRelease=true --console=plain
```
서명 환경이 없는 경우 미서명 빌드(`-PgymnoteSignRelease=false`)와 정식 APK를 구분한다. 출력: `app/build/outputs/apk/release/app-release.apk` 또는 `app-release-unsigned.apk`.

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
& "$sdk\build-tools\35.0.0\apksigner.bat" verify --verbose --print-certs "C:\path\GYMNOTE-release.apk"
& "$sdk\build-tools\35.0.0\aapt.exe" dump badging "C:\path\GYMNOTE-release.apk"
Get-FileHash "C:\path\GYMNOTE-release.apk" -Algorithm SHA256
```
이전 정식 APK와 인증서·패키지·버전을 대조한다. SHA-1은 Drive OAuth 등록용이며 SHA-256 인증서 지문과 APK 해시는 별개다. 수동 작업도 실기기 확인·최종 승인 전에는 게시하지 않는다.

GitHub Actions 대체 게시(`.github/workflows/publish.yml`)는 별도 승인 시에만 검토한다. 현재 기본 절차는 로컬 서명이며 키를 GitHub에 새로 등록하지 않는다. 대체 방식이 필요하면 기존 워크플로와 과거 가이드의 Git 이력을 먼저 확인한다.
