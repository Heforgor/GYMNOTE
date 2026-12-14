# 데이터 및 계산 설계

기존 설계 기본안과 후속 작업에서 기록된 구현 기준을 함께 관리한다. 아래 최신 기준은 이전 기본안보다 우선하되 실제 코드·스키마와의 일치는 해당 작업 시 확인한다. 초기 설계 엔티티 및 미확인 기능을 구현 완료로 간주하지 않는다.
Kotlin/Compose, Room/SQLite, repository + ViewModel/StateFlow, coroutines, DataStore(환경설정), WorkManager(지연 가능한 백업). UI와 계산/저장/외부 API 분리. 단일 앱 모듈로 시작하고 기능별 패키지 분리. minSdk/targetSdk는 개발 환경 확인 후 확정.

## 데이터 계약
모든 사용자 생성 ID는 UUID, 시간은 UTC epoch ms + 기록 당시 zone ID/현지 날짜, 정렬은 명시 position. 생성/수정/삭제 시각, 스키마 버전 보존. 중량은 kg 기준 고정소수점(예: mg 정수), 입력 단위/원본값도 보존; lb=0.45359237kg. 누락은 null, 0과 구분. 외래키 및 인덱스, 트랜잭션 적용. 삭제는 soft delete 기본, 과거 기록은 스냅샷 유지.

| 엔티티 | 핵심 필드 |
|---|---|
| Exercise | id, sourceId, ko/en 이름, 별칭, 장비, 분류, 주/보조근, mediaRef, custom, favorite, archived |
| Gym / Equipment | id, 이름, 기본 여부, 바벨 중량, 원판 종류별 수량, 종목별 증감/중량 방식 |
| Routine | id, 제목, 메모, 정렬, revision, deletedAt |
| RoutineExercise / RoutineSet | routineId, exerciseId, instanceId, position, groupId, 계획 중량/횟수/타입/그립/휴식 |
| Workout | id, routineId nullable, routineRevision, gymId, 제목, 상태(DRAFT/ACTIVE/PAUSED/FINISHED/DISCARDED), 시작/종료/활성 경과, 현지 날짜, 평가, 메모, deletedAt |
| WorkoutExercise | id, workoutId, exerciseId, 이름/장비/근육/중량 방식 스냅샷, position, groupId |
| WorkoutSet | id, instanceId, position, 계획/실제 중량·횟수, 완료, 타입, 그립, RPE/RIR 원본, 휴식 목표, 시작/완료 시각, 실제 휴식 또는 세트간 경과, 측정 방식 |
| SessionState | workoutId, activeInstanceId, activeSetId, pause/elapsed anchors, timer phase/deadline, remaining, boot/session marker |
| Note / Attachment | id, exerciseId 또는 workoutId/routineId, 내용, pinned, 시각, local relative path, MIME, size, hash |
| BodyRecord | id, date, weight, fatPercent, skeletalMuscle, height/BMR optional, photo attachment, deletedAt |
| Profile | nickname, photo, birthDate/age, height, sex for formula (optional) |
| Goal | id, metric, target, period, scope, status, achievedAt |
| CalculatorResult | id, type, inputs, formulaVersion, outputs, timestamp |
| Settings | typed keys, version, UI visibility/order, units, timer, audio, stats, backup |
| BackupHistory / ImportBatch | id, formatVersion, hash, status, timestamp, counts, errorCode |

인덱스: Workout(date,status,deletedAt), WorkoutExercise(exerciseId,workoutId), WorkoutSet(instanceId,position), Note(exerciseId,pinned), BodyRecord(date). 단일 활성 세션 보장. 완료/중단/복원은 원자적 처리. 삭제된 종목/루틴 참조를 cascade로 과거 기록에서 지우지 않는다. 마이그레이션 테스트 필수; destructive migration 금지.

## 통계 및 공식
- 완료한 세트만 집계 기본, 웜업 제외/드랍 포함 기본. 필터는 조회 시 적용하며 원본 수정 금지. 일/주/월 경계는 기록 현지 날짜와 주 시작 설정 기준. 중복 운동 인스턴스는 분리 기록 후 종목별 합산.
- 볼륨 = Σ(실제 중량×횟수). 덤벨 한 손/양손, 체중/보조 중량의 의미를 명시; 환산 계수 미확정 시 별도 표시하고 서로 다른 중량 방식 PR 혼합 금지. 1RM Epley=w(1+r/30), Brzycki=36w/(37-r), 1회는 w. 양수 중량/정수 반복만; 10회 초과 오차 안내, Brzycki 37회 이상 계산 금지. 실제 최대와 추정 최대 분리.
- PR: 최대 중량, 예상 1RM, 동일 중량 최대 반복, 종목 볼륨, 일일 총 볼륨의 기존 집계 설계는 유지한다. 현재 알림 판정은 아래 최신 기준을 따른다.
- 근육별 세트/볼륨과 회복: 아래 최신 기록의 부위별 비교 전용 기준과 다른 통계의 설정을 구분한다. 회복은 의학적 측정이 아닌 참고 시간이다.
- 과부하: 아래 최신 구현 기록의 비교·목표·추천 조건을 따른다. 자동 중량 상승 금지, 사용자가 적용할 때만 변경한다.
- 원판: 좌우 대칭, 바벨 무게 차감 후 반으로 나누고 보유 수량 제한 내 조합 탐색. 정확 조합 우선, 불가 시 목표 이하 가장 가까운 값, 동률이면 원판 수 최소. 목표보다 무거운 바벨 오류 표시. 부동소수점 대신 정수 단위 사용.
- BMR Mifflin-St Jeor=10w+6.25h−5a+(남성 5/여성 −161); Katch-McArdle=370+21.6×제지방량. 제지방량=w×(1−fat%/100), 지방량=w×fat%/100, BMI=w/h(m)^2, FFMI=제지방량/h(m)^2. 골격근량은 제지방량의 일부, BMR에 중복 가산 금지. TDEE=BMR×활동계수(1.2/1.375/1.55/1.725/1.9). 목표 ±200/300 kcal는 예시, 사용자 조절. 운동 소비 칼로리 별도 추정, 중복 합산 주의.
- 매크로: 단백질/지방 g/kg 또는 직접 비율, 탄수화물=(목표 kcal−4P−9F)/4. 음수 불가, 4/4/9 kcal/g, 식사 횟수 양의 정수. 누락 신체값은 입력 요청, 계산 결과는 추정치. 원본과 계산 버전 저장.
- 실제 휴식은 다음 세트 시작 이벤트가 있을 때만 측정; 없으면 세트 완료 간 경과로 표시. 마지막 세트 이후 불필요한 휴식은 통계 제외 기본안.

## 최신 계산·집계 기준 (기존 DEVELOPMENT_STATUS.md에서 이전)

### 부위별 운동 세트 및 볼륨
- 주·월 부위별 볼륨 비교와 운동 세트 카드는 주동근 전용 기록·분류를 공유한다. 완료 세트만, 웜업 제외, 중복 주동근 제거. 보조근 포함 설정과 독립적이며 드랍 설정은 유지한다. 볼륨 요약과 ChangePlot은 동일한 결과를 사용한다. 기존의 다른 통계 및 회복 참고에서 사용하는 공용 기록·보조근 설정은 변경하지 않는다. 이 카드의 이전 보조근 0.5세트 환산 기록은 최신 주동근 전용 규칙으로 대체되었다.
- 주별 비교는 이번 주 현재까지와 지난주 전체를 비교한다. 월별 집계는 기존 기준 유지. 주간 추이 팝업은 해당 요일까지 누적값, 비운동일도 선택 가능, 미래 요일의 이번 주 값은 비워 두고 선·포인트를 만들지 않는다.
- 기록의 추가·수정·삭제·CSV 가져오기는 조회 시 재계산하고 원본 세트는 변경하지 않는다.

### 운동 성장 분석 및 정체기 감지
- 4·8·12주 기간을 기존 Room 설정에 저장하여 메인 요약/상세가 공유한다. 저장값이 없거나 잘못되면 4주. 동일 종목 ID·중량 방식 및 장소 구분 설정을 적용한다. 모든 장소에서 장소 구분이 활성화되면 종목별 최근 장소를 사용한다.
- 운동 구성과 기록된 목표가 같은 최근 구간의 앞선 두 회와 최근 두 회를 비교한다. 앱 자체 초기 변화 기준: 중량 2.5%, 예상 1RM 3%(두 중량 지표 모두 최소 0.5kg), 동일 중량 반복 1회. 정체 의심은 28일 이상에 걸친 비교 세션 6회 이상과 일관된 수행 범위가 필요하다.
- 예상 1RM은 기존 설정 공식을 공유하며 외부 중량 10회 이하 세트에 적용한다. RPE가 있으면 8 이상인 세트에서 추정한다. RPE/RIR, 세트 수·볼륨은 보조 정보이며 누락만으로 분석을 금지하지 않는다. 웜업·미완료·특수 세트 제외, 한 운동의 세트를 여러 세션으로 세지 않는다. 유산소·스트레칭 등 부적합한 종목을 강제 분류하지 않는다.
- 성장 중/유지 중/정체 의심/수행 능력 감소/기록 부족·판정 보류의 구분을 유지한다. 일시적 변화, 지표 충돌, 비교 조건·기록 부족을 고려하고 확인할 수 없는 컨디션·디로딩을 추정하지 않는다. 운동 수행 추세이며 실제 근성장·회복의 확정 측정이 아니다. 임의 합산 점수 금지. 세부 판정과 임계값은 기존 구현 확인 후 유지한다.

### 3대 운동 합계
- 기본 ID: 벤치 `exercises-dataset:0025`, 백 스쿼트 `exercises-dataset:0043`, 컨벤셔널 데드리프트 `exercises-dataset:0032`. 항목마다 정확히 한 선택 ID만 집계하며 기존 다른 ID의 기록은 종목 변경에서 선택한다.
- 종목별 최고 중량 또는 선택 1RM 공식의 최고값 합계. 세 종목 모두 유효 기록이 있어야 합계를 표시한다. 기간 이전 최고값을 계단 그래프에 이어 표시. 장소·드랍 설정 적용, 웜업·미완료·삭제 제외. 기록 수정·삭제·가져오기 시 재계산.

### 점진적 과부하 추천
- 자유운동과 루틴 공통 경로, 양의 외부 중량 일반 세트 중 다음 미완료 세트만 적용 대상. 목표 우선순위: 개별 세트 → 루틴 예정 세트 입력값 → 현재 운동 또는 루틴 목표 → 종목 기본 목표. 루틴의 예정 일반 세트 수를 사용한다.
- 동일 ID·중량 방식·장소·비교 가능한 구성에서 예정 일반 세트 전부가 최근 두 운동 연속 반복 상한을 달성할 때 사용자 지정 단위로 증량 검토. 증가율이 10%를 초과해도 기존 증량 조건을 충족하면 설정 단위로 후보를 표시하고 증가율과 주의를 안내한다. 명시 적용 전에는 중량을 변경하지 않는다. 당시 목표 확인이 어려운 과거 기록은 유지·반복 제안에 활용한다.
- 기존 목표 키를 읽고 운동별·루틴별 계획은 기존 Room 설정에 저장하며 ZIP 설정 내보내기에 포함한다. 선택한 다음 미완료 세트의 중량·횟수만 변경. 완료 세트와 타이머는 보존한다. 스키마·ZIP 형식 유지.

### 최고 기록·회복·열량 및 시간
- 실시간 최고 기록 알림은 허용 유형을 먼저 고르고 유효 완료 세트를 실제 이전 기록과 현재 세션 최고점에 비교한다. 최고 중량 우선, 최초·동률·동일 기록 중복 제외. 예상 1RM·볼륨·반복이 함께 개선될 때 유형 설정 및 기존 우선순위를 유지한다. 과거 기록 편집·가져오기에서는 실시간 알림을 발생시키지 않는다. 5초 표시 상태는 전체 휴식 타이머 창과 공유한다.
- 회복 참고는 최근 완료한 세트의 운동 종료 시각과 경과 시간 기준, 기본 48시간, 선택 12·24·36·48·72·96·120·168시간. 해당 통계의 장소·웜업·드랍·보조근 설정 적용. 종료 시각 없이 날짜만 있으면 날짜만 표시.
- 예상 소비 열량: 운동일보다 앞선 최신 유효 체중(당일·이후·삭제 제외)과 기록 운동시간, 3.5 MET × 3.5 × kg ÷ 200 × 분. 체중 또는 시간이 없으면 미표시. 휴식과 기초 소비량 포함 추정치이며 통계 설정으로 숨길 수 있다. [Adult Compendium](https://pacompendium.com/conditioning-exercise/) · [환산 기준](https://pacompendium.com/corrected-mets/).
- 플랭크는 시작·완료 시각으로 유지 시간을 계산하며 중량/횟수에 저장하지 않는다. 일시정지 및 진행 중 백업 복원은 미완료 플랭크 측정과 해당 휴식 값을 기존 로직으로 초기화한다. 완료 세트는 유지한다.
- 휴식 타이머는 유효 완료 이벤트 시각부터 실제 기한을 계산한다. 낙관적 완료·휴식 UI와 Room 저장 기준을 공유하고 실패 시 되돌린다. 60초 설정이면 시작 직후 59초 표시, 실제 휴식은 60초. 종목별 ± 조절값을 기본 휴식 설정에 저장하고 0초는 명시적 해제다. 선택한 사용자 종료음 재생 실패/삭제 시 클래식 벨; 종료 재생 최대 30초.

### 신체 사진 비교
- 수동 선택 전에는 등록 순서상 최근 두 사진을 사용한다. 날짜별 체중·골격근량·체지방률만 표시하고 누락은 다른 날 값으로 대체하지 않는다. 체지방률 변화는 퍼센트포인트, 증감의 좋고 나쁨을 임의 판정하지 않는다. 사진·Room 원본 보존, JPEG 내보내기는 별도 사본. 대용량 디코딩·합성 메모리와 외부 전송 금지 유지.

## 운동 카탈로그·검색·CSV 데이터 계약
- 원본 텍스트 1,324개와 원본 ID/영문명, 이전 한국어 명칭을 보존한다. 검색·CSV는 공통 정규화와 별칭을 사용한다. 검색은 정확 일치·초성·약칭·부분 일치·제한된 오타 지원. CSV 자동 확정은 정규화한 정확 제목/별칭의 확실한 단일 운동 ID(또는 검토 확정 기본 연결), 기존 사용자 매칭 우선. 정확 제목은 변형 별칭보다 우선하며 장비·자세·동작 명시 충돌 및 동률은 후보 선택으로 남긴다. 조건 정보 누락 자체만으로 정확 후보를 거부하지 않는다. 부분 일치·오타는 추천만.
- 플릭 및 GYMNOTE 신규 가져오기는 CSV 원본과 세트 ID의 관계를 기존 Setting에 저장한다. 매칭 관리 변경은 해당 출처 세트만 트랜잭션으로 이동하고 다음 가져오기에 재사용한다. 수동 확정·기존 확정 연결·직접 추가 세트·다른 출처·출처 불명·메모·원래 값 보존. 이전 출처 불명 기록의 추정 이전 금지. 자체 CSV는 정확 ID의 유산소 종목 자동 연결, 플릭 실제 파일 및 실기기 검증은 별개다.
- 동일한 동작·장비로 확정된 운동만 기존 참조 이전 경로로 통합한다. `gymnote-smith-squat` → `exercises-dataset:0770`; 기본 머신 숄더 프레스와 0603 통합. 로우바·프론트 등 별도 변형 및 동작이 다른 0697/1766 유지. 원본 기록/루틴 스냅샷·세트·즐겨찾기·메모·목표·CSV·병합 참조 보존. 기본 랫 풀다운 `exercises-dataset:0150`과 머신 랫 풀다운의 검토 연결 `exercises-dataset:0579`를 혼동하지 않는다. 머신 핵 스쿼트는 `gymnote-hack-squat`.
- 신규 커스텀 병합은 원본 소속·연결 이력을 기존 Setting에 기록한다. 병합/분리는 각각 단일 트랜잭션, 원본 ID·스냅샷·루틴·메모·목표·CSV 연결 복원. 대상에 나중에 등록된 기록은 대상에 유지. 원본 미디어는 병합 중 백업 첨부로 보관. 과거 소속 없는 병합은 정확 분리 불가.
- 초기 Room은 빈 DB에서 기본 운동만 초기화하며 `:app:verifyProductionData`에서 양산 자산의 CSV·DB·백업 ZIP·기본 ID를 검사한다. 활성 기본 운동 수는 카탈로그 변경에 따라 달라지므로 현재 생성 자산을 기준으로 확인한다(이전 검토 결과 1,374개).
- 부위 필터는 주동근만 사용한다. 복합 운동 43개의 주요 부위는 `app/src/main/assets/catalog/muscle-focus.tsv`에서 관리한다. 모호한 1328·1343은 원본 분류 유지. 생성 스크립트와 번역·별칭·분류·미디어 매핑을 재사용한다.
- 미디어: 기기에서 권한 있는 ZIP을 가져오고 백업 제외 디렉터리에 저장한다. 권리 불명 원본 Gym visual 바이너리는 APK/Git에 넣지 않는다. README의 Workout Guide 직접 연결, 기기 원본 우선 대체표, Everkinetic 및 라이선스 고지를 따른다. 목록·기록·선택에는 시작 자세, 상세 탭 시만 재생하고 다시 탭/이탈 시 정지. 가장 이른 단일 자세를 우선하고 겹친 자세는 건너뛰며 불가 시 기본 아이콘. 실제 이미지가 있는 경우만 확대하고 원본 GIF가 있을 때 팝업 재생 버튼 제공. 투명·비정형 배경과 흰 기구 세부를 보존하고 원본 비율 유지.
- 번역 보류: 1623의 그립 설명 충돌, 1349·1351의 명칭/본문 충돌. 추가 근거가 필요한 ID: `0118`, `0139`, `0165`, `0177`, `0200`, `0203`, `0213`, `0580`, `0808`, `0815`, `0816`, `1320`, `1321`, `1323`, `1349`, `1351`, `1439`, `2327`, `2736`, `3195`. 확인 전 임의 번역·동작 판정 금지.

### 검토 확정 운동 ID
원본 카탈로그와 별개로 검토 20종목(신규 12·기존 8) 및 신규 추가 제외 6종목의 검색·CSV 연결을 아래와 같이 기록했다. `reviewed-exercises.json` 및 생성 스크립트의 현재 자산과 대조하고 ID를 임의 변경하지 않는다. 머신 로우 로우는 시티드에 연결하며 스탠딩은 별도다.

| 종목 또는 CSV 원본명 | 최종 운동 ID |
| --- | --- |
| 네거티브 풀업 | `gymnote-negative-pull-up` |
| 덤벨 스퀴즈 벤치 프레스 | `gymnote-dumbbell-squeeze-press` |
| 리버스 V 스쿼트 | `gymnote-reverse-v-squat` |
| 머신 딥스 | `exercises-dataset:0019` |
| 머신 랫 풀다운 | `exercises-dataset:0579` |
| 머신 시티드 로우 로우 | `gymnote-seated-machine-low-row` |
| 머신 스탠딩 로우 로우 | `gymnote-standing-machine-low-row` |
| 머신 벤트오버 레터럴 레이즈 | `gymnote-machine-bent-over-lateral-raise` |
| 바벨 스탠딩 숄더 프레스 | `gymnote-overhead-press` |
| 바이시클 크런치 | `exercises-dataset:0003` |
| 밴드 어시스티드 딥스 | `gymnote-band-assisted-dip` |
| 스미스 머신 힙 쓰러스트 | `exercises-dataset:0756` |
| 어시스티드 머신 풀업 | `gymnote-assisted-pull-up` |
| EZ바 라잉 트라이셉스 익스텐션 | `gymnote-ez-bar-lying-triceps-extension` |
| 케이블 로프 오버헤드 트라이셉스 익스텐션 | `exercises-dataset:0194` |
| 케이블 크로스오버 플라이 | `exercises-dataset:0188` |
| 케이블 크로스오버 하이 플라이 | `gymnote-high-to-low-cable-crossover` |
| 티바로우 머신 데드리프트 | `gymnote-t-bar-machine-deadlift` |
| 플랭크 | `gymnote-plank` |
| 플레이트 숄더 프레스 | `gymnote-plate-loaded-shoulder-press` |
| 인클라인 체스트 프레스 | `exercises-dataset:1299` |
| 스미스 밀리터리 프레스 | `exercises-dataset:0774` |
| 머신 리버스 플라이 | `exercises-dataset:0602` |
| 덤벨 리어 델트 레이즈 | `exercises-dataset:2292` |
| 덤벨 컨벤셔널 데드리프트 | `exercises-dataset:0300` |
| 이지바 바이셉 컬 | `exercises-dataset:0447` |
