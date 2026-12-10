# 백업·복원·데이터 이동
## 로컬 우선
Room은 유일한 원본. 자동 저장은 입력 확정/완료/상태 전이마다 트랜잭션. 앱 삭제 시 앱 전용 저장소는 지워질 수 있으므로 사용자가 선택한 외부 폴더(Storage Access Framework, 지속 URI 권한) 또는 Drive 백업 제공. 매일 및 운동 완료 후 자동 백업, 수동, Wi-Fi 옵션, 최근 10개 정상 백업 보관. OS 스케줄링 때문에 정확한 시각 보장 금지.
Android 자동 백업은 비활성화되어 있다. Android 12 이상 기기 이동 규칙에서도 앱 파일, DB, 환경설정, 외부 파일과 기기 보호 영역을 제외한다. 사용자가 시작한 앱 내 백업·복원과 동일 패키지 업데이트는 기존 흐름을 사용한다.

## 파일 형식 (설계안)
ZIP: manifest.json(formatVersion, appVersion, schemaVersion, createdAt, counts, hashes), 일관된 DB 스냅샷 또는 버전 지정 JSON, attachments/ (사진/영상/사용자 음성/폰트), settings. DB 파일 단순 복사 금지: WAL 포함 일관된 스냅샷 또는 읽기 트랜잭션 기반 논리 내보내기. 인증 토큰·서명키·오류 로그 제외. 원본 운동 카탈로그 미디어는 재설치 자산으로 별도 관리. 임시 파일 작성→해시/읽기 검증→최종 파일 확정, 성공 이후만 오래된 백업 삭제. 백업 실패 시 기존 정상 파일 유지.
## Google Drive
선택적 OAuth, Drive API drive.file 최소 권한 후보. 사용자 계정/폴더 선택, GYMNOTE 폴더와 앱 생성 파일 ID 관리. 최신 파일 및 날짜별 이력(동일 날짜 충돌 방지 timestamp). 앱 인증 클라이언트/패키지/SHA 설정 및 토큰 갱신 실기기 검증 필요. 비밀키/토큰을 Git에 저장하지 않음. 오프라인 큐, 지수 백오프, 중복 작업 방지, 계정 변경 시 기존 파일 자동 삭제 금지. 성공/실패/마지막 백업 상태 표시. 실시간 다중 기기 동기화는 범위 아님. 민감한 사진/신체 데이터 포함 사실 안내; 선택적 암호화는 별도 설계 검토.

### Google Drive 연결 및 재설정

1. Google Cloud Console에서 본인이 관리하는 프로젝트를 선택한다. **APIs & Services → Library → Google Drive API → Enable**을 누른다. [Drive API 라이브러리](https://console.cloud.google.com/apis/library/drive.googleapis.com)
2. **Google Auth Platform → Branding / Audience**에서 앱 표시 정보와 대상을 설정한다. 외부 앱을 테스트 상태로 유지한다면 **Audience → Test users**에서 본인이 로그인할 계정을 추가한다. [Google Auth Platform](https://console.cloud.google.com/auth/overview)
3. **Clients → Create client → Android**에서 package name에 `com.heforgor.gymnote`, SHA-1에 실제 설치할 APK의 서명 인증서 SHA-1을 입력한다. 개발키 APK와 정식 키 APK를 모두 테스트할 경우 새 패키지명으로 SHA-1별 Android 클라이언트를 등록한다. 이전 패키지명으로 등록한 OAuth 클라이언트는 새 APK에 적용되지 않는다.
4. 설치한 앱에서 **메뉴 → 백업·복원, 가져오기·내보내기 → Google Drive 연결**을 누른다. Google 권한 화면에서 백업 계정을 선택하고 동의한다. 앱은 `drive.file` 범위를 요청한다.
5. **Drive 백업 폴더 선택**에서 연결된 계정에 앱이 만든 폴더를 선택하거나 새로 만든다. 백업을 한 번 저장하고 **Drive 백업 이력**에서 파일과 복원 미리보기를 확인한다. 자동 백업, Wi-Fi 조건, 권한 거부 또는 계정 변경 시 로컬 기록 접근도 확인한다.

## 복원
파일 크기/경로 traversal/압축폭탄/형식/해시/버전 검증, 미리보기(날짜·개수), 현재 데이터 별도 백업, 진행 중 운동 있으면 먼저 종료/보존 안내. 임시 DB에 마이그레이션 및 무결성 검사 후 원자적 교체 또는 병합. 실패 시 기존 데이터 그대로. 병합 UUID 기준, 충돌 사용자 확인, 첨부 해시 중복 제거, 삭제 tombstone 보존. 복원 후 통계 재계산 및 설정 반영. 새 버전 파일을 구버전에서 무리하게 복원 금지.
## CSV
UTF-8, 헤더/단위/날짜 명시, 따옴표/줄바꿈 escaping, Excel 수식 주입 방지. 운동/세트/신체/루틴/메모별 파일 및 기간 필터. CSV는 완전 백업 대체 아님. 외부 앱은 실제 샘플 확보 후 매핑(날짜, 종목, 중량 단위, 반복, 세트, 메모), 미리보기, 미매핑 종목 수동 연결, 중복 후보 확인, 오류 행 보고, 전체 취소/롤백. 플릭 호환성 미검증.
## 업데이트
패키지명·서명키 고정, versionCode 증가, 서명키 별도 안전 백업. 업데이트 전 사용자 백업 안내/앱 내 백업, DB 마이그레이션 테스트. 비공개 GitHub 업데이트 확인은 인증/배포 설계 확정 후 구현; 토큰 내장 금지. 오류 로그는 로컬 제한 보관, 개인정보/토큰 제거 후 사용자 내보내기.
