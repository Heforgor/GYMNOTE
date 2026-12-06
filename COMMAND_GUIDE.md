# GYMNOTE 명령어 사용 가이드

이 문서는 사용자가 Android Studio의 Codex(Agent) 또는 Terminal에서 필요한 명령어를 찾아 복사하기 위한 개인용 사용 설명서다. `AGENTS.md`는 AI의 고정 개발 규칙이고, `release.ps1`은 실제 출시 자동화 스크립트다. 이 문서 자체는 자동으로 실행되지 않는다.

> 사용 방법: 아래에서 필요한 작업 하나를 선택해 코드 블록을 복사한다. `[수정 내용]`, `[오류 내용]` 등은 실제 요청으로 바꾼다. 여러 작업을 무조건 한꺼번에 실행하지 않는다.

## 1. Codex에 보내는 명령어

### 새 채팅에서 개발 이어가기

```text
AGENTS.md의 지침을 준수하고 DEVELOPMENT_STATUS.md에서 현재 상태를 확인해. 기존 로컬 변경사항을 보존하고 다음 요청에 필요한 파일만 읽어.
```

### 오류 수정

```text
[오류 메시지 또는 첨부한 로그]의 실제 원인을 확인하고 필요한 부분만 수정해. 이미 완료한 수정과 검증을 반복하지 마. 기존 기능을 삭제하거나 검증을 약화해 오류를 숨기지 마. 수행한 검증과 미검증 항목을 구분해 보고해. 버전 변경, 커밋·푸시, 신규 출시는 하지 마.
```

### GitHub Actions 오류 수정

```text
[실패한 GitHub Actions 실행 링크첨부]의 실제 실패 로그를 확인해. 앱 코드 오류, 오래된 테스트, 테스트 환경 오류를 구분하여 실패한 항목만 수정해. 테스트 삭제·skip·검증 약화로 통과시키지 마. 필요한 컴파일 및 대상 검증만 수행하고 DEVELOPMENT_STATUS.md와 TEST_CHECKLIST.md를 갱신해. 버전 변경, APK 재빌드, 커밋·푸시 및 신규 출시는 하지 마.
```

### 개발 내용만 GitHub에 저장 (출시하지 않음)

```text
이번 작업의 변경사항만 검토하여 목적에 맞는 커밋 메시지로 현재 개발 브랜치에 커밋·푸시해. 무관한 변경, 개인 데이터, 서명키 및 임시 파일은 포함하지 마. 기존 검증을 반복하지 말고 자동 실행된 GitHub Actions 링크를 제공해. 버전 변경, Release 빌드, 태그 생성, 신규 출시는 하지 마.
```

### 출시 자동화 실행 (Codex 이용)

```text
출시해줘.
```

특정 버전을 지정하려면:

```text
GYMNOTE v1.0.3 출시해줘.
```

기존 `release.ps1` 및 저장된 서명 프로필을 사용한다. 예시 버전은 실제 다음 출시 버전에 맞게 바꾼다. `AGENTS.md`에 등록된 버전 생략 규칙은 최신 정식 출시 버전의 마지막 숫자를 증가시키는 방식이다. 출시 전 CI 및 실기기 검증과 최종 게시 승인은 유지한다.

README의 제목, 본문, 이미지, 링크와 서식은 사용자가 직접 관리한다. 일반 개발에서는 README를 자동으로 수정하지 않는다. 정식 게시 성공 후 지정된 `정식 출시 …` 한 줄의 버전 번호, versionCode 및 두 링크만 갱신한다.

## 2. Terminal에서 직접 실행하는 명령어
Android Studio 하단 **Terminal** (`Alt + F12`)을 열고 프로젝트 최상위 폴더에서 실행한다. 아래 PowerShell 명령은 Codex에게 보내는 요청이 아니라 터미널에 입력하는 실제 명령이다.
### 다음 버전 직접 출시 (Codex 사용량 절약)
```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\release.ps1
```

이 명령은 다음 패치 버전의 출시 준비를 시작한다. 버전을 지정하려면 명령 뒤에 `-Version 1.0.3`(예시)을 붙인다. 작업 트리가 깨끗하고 로컬 HEAD와 원격 브랜치가 같은 커밋이어야 한다. 해당 커밋의 최신 Android CI에서 `build`와 `instrumented`가 모두 성공해야 APK를 준비한다. 그 외 상태에서는 빌드 전에 중단한다. 서명 후보 APK를 기존 앱 위에 설치해 기록과 주요 기능을 확인한 후, 스크립트가 안내하는 정확한 출시 태그를 입력한다. 확인하지 않았다면 게시를 승인하지 않는다.

직접 실행 시 스크립트 실행 자체에는 Codex 모델을 사용하지 않는다. 단, 오류 분석을 다시 Codex에 요청하면 AI 사용량이 소모된다. 빌드 입력과 APK를 확인할 수 있는 서명 후보는 재사용하고, 나머지는 서명 빌드를 한 번 실행한다. 빌드 오류는 로그 경로를 확인해 별도로 처리한다.

## 개발 완료 후 정식 출시 순서
1. **Keep All** — Codex가 수정한 내용을 확정하고 저장한다.
2. **커밋·푸시** — 수정된 코드를 로컬 Git과 GitHub에 저장한다.
3. **GitHub에서 Actions 확인** — build와 instrumented가 모두 성공했는지 확인한다. 실패했다면 오류를 수정한 후 다시 커밋·푸시한다.
4. **Terminal 실행 (`Alt + F12`)** — 아래 출시 명령어를 입력한다. 버전 번호는 자동으로 증가한다.
   ```powershell
   powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\release.ps1
   ```
6. **출시 승인** — Terminal에서 요구하는 출시 태그를 입력한다.
CI-verified source: 70d2ae8b1459ab831f42838670ab761d3d4cc9e4
After testing the APK over the existing app on a device, type (출시버전) to commit, push and publish: 출시버전 똑같이 입력 ex)v1.0.3

7. **출시 확인** — GitHub Releases와 Obtainium에서 신규 버전이 정상적으로 등록됐는지 확인한다.
※ 출시 자동화 개선 및 검증 완료를 전제로 한다.
※ 권장 Codex 추론 수준: 커밋·푸시는 Low, Terminal 직접 출시는 Codex 사용 불필요.

## 출시 없이 수정사항만 GitHub에 저장하는 순서
1. **Keep All** — Codex가 수정한 내용을 확정하고 저장한다. 개발 문서 갱신과 필요한 검증이 완료됐는지 확인한다.
2. **Commit and Push** — `Alt + 0`으로 Commit 창을 열고 변경 파일 선택 및 커밋 메시지 작성 후 직접 커밋·푸시한다.
3. **GitHub Actions 확인** — build와 instrumented(깃헙브 액션에서 확인가능)가 모두 성공했는지 확인한다.
4. **오류 발생 시** — 실패 로그를 Codex에 전달하여 수정한 후 다시 커밋·푸시한다.
5. **저장 완료** — 모든 검사가 성공하면 작업을 종료하거나 다음 개발 작업을 진행한다.
※ 버전 변경, Release APK 빌드 및 신규 출시는 진행하지 않는다.
※ 권장 Codex 추론 수준: 오류 수정 시 Low~Medium, 나머지 과정은 Codex 사용 불필요.
## 3. Android Studio 및 GitHub 확인 방법

| 작업               | 방법                                                            |
|--------------------|-----------------------------------------------------------------|
| 프로젝트 파일 보기 | `Alt + 1` → Project 보기                                        |
| 파일 이름 검색     | `Ctrl + Shift + N`                                              |
| 파일 내 코드 검색  | `Ctrl + F`                                                      |
| 파일 저장          | `Ctrl + S`                                                      |
| 커밋 창 열기       | `Alt + 0`                                                       |
| 로컬 Git에 기록    | 변경 파일 선택 → 커밋 메시지 → Commit                           |
| GitHub에 기록      | 변경 파일 선택 → 커밋 메시지 → Commit and Push                  |
| 자동 테스트 확인   | [GitHub Actions](https://github.com/Heforgor/GYMNOTE/actions)   |
| 정식 출시 확인     | [GitHub Releases](https://github.com/Heforgor/GYMNOTE/releases) |
| 전체 코드 확인     | [GYMNOTE 저장소](https://github.com/Heforgor/GYMNOTE)           |

커밋 메시지는 변경사항을 설명하는 이름이며 실행 명령이 아니다. 일반 Commit and Push는 소스 코드를 저장하는 것이고, 정식 Release 게시와는 별개다. GitHub Actions의 `build`와 `instrumented` 결과를 확인하고, 실패 시 실패한 실행 링크를 Codex에 전달한다.

## 4. 관련 파일과 역할

| 파일                                                       | 역할                             |
|------------------------------------------------------------|----------------------------------|
| [AGENTS.md](AGENTS.md)                                     | AI의 고정 지침 및 실행 규칙      |
| [release.ps1](release.ps1)                                 | Windows 출시 자동화 실행 코드    |
| [RELEASE_GUIDE.md](RELEASE_GUIDE.md)                       | 출시 환경 및 상세 절차           |
| [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md)             | 개발 상태 및 다음 작업           |
| [TEST_CHECKLIST.md](TEST_CHECKLIST.md)                     | 실제 검증 및 미검증 기록         |
| [CHANGELOG.md](CHANGELOG.md)                               | 전체 변경 이력                   |
| [release-notes/UNRELEASED.md](release-notes/UNRELEASED.md) | 다음 출시의 변경사항 원본        |