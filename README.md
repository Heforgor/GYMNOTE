# GYMNOTE (짐노트)

정식 출시 `1.0.6` · versionCode `28` · [출시 노트](release-notes/v1.0.6.md) · [GitHub 릴리스](https://github.com/Heforgor/GYMNOTE/releases/tag/v1.0.6)

## 목적
운동 일지

## 운동 데이터
운동 목록의 **전체**에는 [exercises-dataset](https://github.com/hasaneyldrm/exercises-dataset/tree/7455efae41b330c265e7cd4b78dfa848e7ce5ebd) 1,324종과 커스텀 종목이 표시된다. 기존 80종은 같은 ID로 검색하거나 즐겨찾기에서 다시 열 수 있다. 검색은 이름·영문·별칭을 사용하며, 기본 랫 풀다운처럼 검색에 잘 맞는 기본 종목을 먼저 표시한다. 기존 운동 기록과 루틴은 각자 저장된 종목 ID를 계속 참조한다. 유산소 29종은 목록과 운동 방법에서 확인할 수 있다.
`python3 .github/scripts/import_exercise_catalog.py`는 원본 JSON과 라이선스를 고정 커밋에서 내려받아 해시를 확인하고 APK용 자산을 생성한다. `--check`를 쓰면 저장된 자산과 재생성 결과를 비교한다. `catalog/`에서 공통 용어, 예외 명칭, 검색 별칭과 분류 표기를 관리한다. 운동 방법은 원본의 한국어·영어 텍스트를 사용한다. 원본 라이선스는 앱 정보에서 열 수 있다.
### 추가 운동 일러스트
Workout Guide 일러스트가 연결된 운동은 목록과 기록에 첫 자세를 표시한다. 상세에서 이미지를 누르면 세 자세를 반복 표시하고, 다시 누르면 첫 자세로 돌아간다. Workout Guide에 직접 연결되지 않은 운동은 기기의 원본 미디어를 우선 사용한다. 원본이 없으면 검토된 대체표의 시작 자세를 표시한다. 대체표에는 애니메이션이 없는 Everkinetic 시작 자세도 포함된다.
`catalog/workout-guide-mapping.tsv`는 기존 GYMNOTE 운동 ID와 Workout Guide 운동을 연결한다. [초기 미매칭 검토표](catalog/workout-guide-review.tsv)에는 미연결 운동과 후보 이미지 페이지를 기록했다. 이후 확정한 대체 표시는 연결표의 `fallback` 항목에서 확인할 수 있다. 에셋 묶음을 다시 만들려면 `.github/scripts/import-workout-guide.ps1 -SourceZip <Workout Guide ZIP>`을 사용한다. 원본 SVG와 프레임별 출처가 함께 포함되며 앱 설정의 라이선스에서 고지를 확인할 수 있다. [Workout Guide](https://bryllim.github.io/workout-guide/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
운동 목록의 시범 이미지를 누르면 원본 비율로 확대해 자극 부위를 볼 수 있다. 팝업은 원본 GIF가 등록된 경우에만 재생 버튼을 표시한다.