# GYMNOTE (짐노트) — 개발 명세서
기획 기준일: 2026-12-03 | 명세 버전 1.0 | 구현 상태: v0.9.9 개발 빌드

## 목적
개인용 Android 운동 기록 APK. 인터넷이나 회원가입 없이 근력 운동을 빠르고 정확하게 기록하고, 장기간 운동·신체 변화를 분석한다. 기존 플릭 화면을 사용 흐름과 배치의 참고자료로 삼되 GYMNOTE의 독립 브랜드, 라임 포인트, 프리텐다드를 사용한다. 실제 기록 및 사진은 사용자 기기에 저장하고 선택적으로 Google Drive에 백업한다.

## 개발 시작 순서
1. `AGENTS.md`를 먼저 읽고 변경 금지 사항 및 개발 규칙 확인.
2. `REQUIREMENTS.md` → `UI_DESIGN.md` → `INTERACTIONS.md`로 기능/화면/행동 확인.
3. `DATABASE.md`, `BACKUP.md`로 데이터 계약 확정.
4. `ROADMAP.md`의 단계별 작업을 하나씩 진행. `TEST_CHECKLIST.md`를 해당 단계에서 검증하고 `CHANGELOG.md` 갱신.
5. `references/INDEX.md`에서 화면별 원본을 찾는다. 이미지 자체는 참고용이며 APK에 자동으로 포함하지 않는다.

| 파일 | 역할 |
|---|---|
| AGENTS.md | Codex/Astra 개발 지침 |
| REQUIREMENTS.md | 기능별 요구사항, 기본값과 범위 |
| UI_DESIGN.md | 화면 구성, 디자인 시스템, 이미지 연결 |
| INTERACTIONS.md | 상태 전이, 터치 및 예외 처리 |
| DATABASE.md | 데이터 모델, 계산 규칙, 기술 설계 |
| BACKUP.md | 로컬/Drive 백업, 복원, CSV, 보안 |
| ROADMAP.md | 버전별 개발 및 승인 기준 |
| TEST_CHECKLIST.md | 검증 목록 |
| CHANGELOG.md | 변경 이력 |

## 우선순위와 상태 표시
- **확정**: 대화에서 합의한 기능과 사용자 명시 지시. 정식 v1.0 범위.
- **설계 기본안**: 구현을 위해 제안한 세부 규칙/값. 실기기 확인 후 조정 가능하며 변경 시 기록.
- **검증 필요**: 라이선스, 외부 서비스, 기기별 동작 등 아직 확인하지 못한 것. 구현 완료로 표시 금지.
- **후속 버전**: 유산소 기록. 초기 구조만 고려.

## 개발 시작 전에 확인할 사항
- 사용할 Android 기기/OS와 Android Studio·SDK 버전, 패키지명(안: `com.gymnote.app`), 서명 키 보관 방식, 저장소 이름. 임의의 최종 패키지명을 고정하지 말 것.
- 운동 데이터 소스 및 영상·근육 이미지의 사용 권한, 한국어 명칭 품질, 앱 크기. 권리가 확인되지 않은 자산은 앱에서 제외하고 대체.
- Google OAuth 클라이언트·인증 방식·서명 SHA 및 실제 API 동작, 비공개 GitHub 업데이트 인증 방식. 현재 계정에 접근하거나 실제 백업을 생성한 것이 아님.
- 스크린샷에서 정확한 dp/sp 값을 역산할 수 없으므로 첫 실제 Compose 화면에서 크기와 간격을 확인하고 승인받는다.
- 최초 명세 배포에는 개발 문서와 참고 이미지가 포함됐다. 현재 Android 앱 소스는 `app/`에 있다.

## Codex/Astra 첫 요청 예시
> 이 폴더의 AGENTS.md와 README.md를 먼저 읽고 나머지 명세 및 참고 이미지 인덱스를 확인해. 아직 앱 전체를 구현하지 말고 ROADMAP.md의 v0.1 범위만 수행해. 실제 개발 환경과 라이선스 등 검증 필요 항목을 확인하고 구현 계획을 알려준 뒤, 해당 범위의 코드·빌드·테스트 결과를 보고해. 승인하지 않은 기능 추가나 디자인 변경은 하지 마.

## 개발 빌드 받기

비공개 저장소의 [Android APK 워크플로](https://github.com/Heforgor/GYMNOTE/actions/workflows/android.yml)에서 `codex/gymnote-android` 브랜치의 실행을 연다. 실행 화면의 **Artifacts → GYMNOTE-debug** ZIP 안에 APK와 SHA-256 확인 파일이 있다. Android 8.0(API 26) 이상에서 설치할 수 있다.

Windows 로컬 개발, 개발 APK 설치, 정식 서명, Drive OAuth 및 GitHub Releases 게시 순서는 [설치·검증·릴리스 안내](RELEASE_GUIDE.md)에 있다.

GitHub의 각 호스팅 러너는 개발용 디버그 키를 생성할 수 있다. 기기에 설치된 앱과 APK 서명이 일치할 때만 Android에서 앱을 업데이트한다. 정식 배포에서도 `com.gymnote.app`을 사용한다. 개발 APK와 정식 APK의 키가 다를 때는 검증된 ZIP 백업으로 기록을 이전한다.

## 로컬 검증

JDK 21, Android 플랫폼 35와 빌드 도구 35.0.0을 사용했다. 설치된 Android SDK를 환경에 연결한 뒤 Wrapper를 실행한다.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest
```

워크플로를 수동 실행할 때 `verify_debug_upgrade`를 선택하면 한 에뮬레이터에 같은 개발용 키로 빌드한 v0.1과 현재 버전을 순서대로 설치해 Room 마이그레이션과 앱 내부 파일 보존을 검사한다.

## 기본 운동 데이터

운동 목록의 **전체**에는 [exercises-dataset](https://github.com/hasaneyldrm/exercises-dataset/tree/7455efae41b330c265e7cd4b78dfa848e7ce5ebd) 1,324종과 커스텀 종목이 표시된다. 기존 80종은 **기존 종목**에서 같은 ID로 검색하거나 기록할 수 있다. 기존 운동 기록과 루틴은 각자 저장된 종목 ID를 계속 참조한다. 유산소 29종은 목록과 운동 방법에서 확인할 수 있다.

`python3 .github/scripts/import_exercise_catalog.py`는 원본 JSON과 라이선스를 고정 커밋에서 내려받아 해시를 확인하고 APK용 자산을 생성한다. `--check`를 쓰면 저장된 자산과 재생성 결과를 비교한다. `catalog/`에서 공통 용어, 예외 명칭, 검색 별칭과 분류 표기를 관리한다. 운동 방법은 원본의 한국어·영어 텍스트를 사용한다. 원본 라이선스는 앱 정보에서 열 수 있다.

### 기기에서 운동 미디어 가져오기

**메뉴 → 설정 → 운동 미디어 → 미디어 ZIP 선택**에서 사용 권한이 있는 ZIP을 연다. 원본 `images/<운동 ID>-<미디어 ID>.jpg` 또는 `videos/<운동 ID>-<미디어 ID>.gif` 경로와 일치하는 180×180 파일을 인식한다. 저장소 ZIP처럼 바깥 폴더 하나가 있어도 된다. 다른 이름의 파일은 건너뛴다. 이미 저장한 종목은 ZIP에 포함된 이미지 또는 GIF만 갱신한다.

인식된 파일은 앱 전용 저장소에서 오프라인으로 사용한다. 이 미디어는 운동 기록 ZIP 백업과 분리되어 있어 기기를 바꾸면 권한을 확보한 ZIP에서 다시 가져온다. 운동 목록, 운동 상세, 운동 기록에서 시범을 볼 수 있다. GIF의 첫 프레임을 목록 썸네일로 사용하고, 상세 화면에서 동작 재생을 눌러 GIF를 재생한다.

APK는 운동 ID와 미디어 ID의 연결표를 포함한다. `python3 .github/scripts/map_exercise_media.py --check`는 원본 JSON의 ID·파일명·고지와 연결표를 대조한다. 원본 저장소의 MIT 고지는 미디어를 제외하며, 이미지·GIF의 이용 범위는 권리자의 조건을 따른다. [원본 미디어 고지](https://github.com/hasaneyldrm/exercises-dataset/blob/7455efae41b330c265e7cd4b78dfa848e7ce5ebd/NOTICE.md)

## Google Drive 개발 검증

파일 선택기가 지원하는 저장소에서는 기본 ZIP을 수동 저장·복원할 수 있다. Drive API의 직접 백업은 사용자가 권한 화면에서 승인한 계정에 `drive.file` 범위로 접근한다. Google Cloud OAuth에 확정 패키지 및 해당 APK 서명 인증서 SHA-1을 등록하고 실제 기기에서 검증해야 한다. 인증 토큰은 ZIP이나 저장소에 포함하지 않는다.

## 정식 배포 준비

배포 패키지명은 사용자 승인에 따라 `com.gymnote.app`으로 고정한다. 정식 서명에는 사용자가 저장소 밖에서 관리하는 암호화 키스토어를 사용한다. 사용자 관리 환경에서 `GYMNOTE_SIGNING_STORE`, `GYMNOTE_SIGNING_STORE_PASSWORD`, `GYMNOTE_SIGNING_ALIAS`, `GYMNOTE_SIGNING_KEY_PASSWORD`를 제공하고 `./gradlew assembleRelease -PgymnoteSignRelease=true`를 실행한다. `apksigner verify --print-certs`로 서명과 인증서 지문을 확인한다. 후속 정식 배포는 같은 패키지명·배포 키와 증가한 versionCode를 사용한다. 현재 후보는 `1.0.0-rc.1`이며 versionCode는 21이다.
