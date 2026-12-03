# 데이터 및 계산 설계 (구현 기본안)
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
- PR: 최대 중량, 예상 1RM, 동일 중량 최대 반복, 종목 볼륨, 일일 총 볼륨. 동일 기록 재알림 금지, 장소별/통합 구분. 수정·삭제·복원·설정 변경 후 재계산. 과거 기록 수정은 실시간 PR 축하 제외 기본안.
- 근육별 세트/볼륨: 주동근과 보조근 분리, 보조근 가중치 및 회복 모델은 검증 필요. 회복은 시간 경과/세트/RPE 기반 참고 추정, 의학적 측정 아님. 알고리즘 버전 기록, 원자료 부족 시 미표시.
- 과부하 기본안: 같은 장소/종목/중량 방식의 최근 완료 세트와 목표 반복 범위, RPE를 참고. 목표 반복 달성 및 여유 있으면 설정 증감 단위 증가 제안, 미달/높은 RPE면 유지 또는 감소 제안. 목표 범위 없거나 기록 부족 시 자동 판단 금지. 사용자가 적용할 때만 변경.
- 원판: 좌우 대칭, 바벨 무게 차감 후 반으로 나누고 보유 수량 제한 내 조합 탐색. 정확 조합 우선, 불가 시 목표 이하 가장 가까운 값, 동률이면 원판 수 최소. 목표보다 무거운 바벨 오류 표시. 부동소수점 대신 정수 단위 사용.
- BMR Mifflin-St Jeor=10w+6.25h−5a+(남성 5/여성 −161); Katch-McArdle=370+21.6×제지방량. 제지방량=w×(1−fat%/100), 지방량=w×fat%/100, BMI=w/h(m)^2, FFMI=제지방량/h(m)^2. 골격근량은 제지방량의 일부, BMR에 중복 가산 금지. TDEE=BMR×활동계수(1.2/1.375/1.55/1.725/1.9). 목표 ±200/300 kcal는 예시, 사용자 조절. 운동 소비 칼로리 별도 추정, 중복 합산 주의.
- 매크로: 단백질/지방 g/kg 또는 직접 비율, 탄수화물=(목표 kcal−4P−9F)/4. 음수 불가, 4/4/9 kcal/g, 식사 횟수 양의 정수. 누락 신체값은 입력 요청, 계산 결과는 추정치. 원본과 계산 버전 저장.
- 실제 휴식은 다음 세트 시작 이벤트가 있을 때만 측정; 없으면 세트 완료 간 경과로 표시. 마지막 세트 이후 불필요한 휴식은 통계 제외 기본안.
