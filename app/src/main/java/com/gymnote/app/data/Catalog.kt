package com.gymnote.app.data

/**
 * Original starter catalog. Keep the slug stable when names or metadata change.
 * The rows use common exercise names and contain no third-party media or instructions.
 */
internal object Catalog {
    val entries: List<Exercise> = """
bench-press|바벨 벤치 프레스|Barbell Bench Press|가슴|삼두,어깨|바벨|벤치프레스
incline-bench|인클라인 바벨 벤치 프레스|Incline Barbell Bench Press|가슴|어깨,삼두|바벨|
close-grip-bench|클로즈 그립 벤치 프레스|Close Grip Bench Press|삼두|가슴,어깨|바벨|좁은 벤치
dumbbell-bench|덤벨 벤치 프레스|Dumbbell Bench Press|가슴|삼두,어깨|덤벨|
incline-dumbbell-bench|인클라인 덤벨 프레스|Incline Dumbbell Press|가슴|어깨,삼두|덤벨|
dumbbell-fly|덤벨 플라이|Dumbbell Fly|가슴|어깨|덤벨|
cable-fly|케이블 플라이|Cable Fly|가슴|어깨|케이블|케이블 크로스오버
pec-deck|펙덱 플라이|Pec Deck Fly|가슴|어깨|머신|펙 덱
chest-press|체스트 프레스|Machine Chest Press|가슴|삼두,어깨|머신|
push-up|푸시업|Push-Up|가슴|삼두,어깨,복근|맨몸|팔굽혀펴기
dip|딥스|Dip|가슴,삼두|어깨|맨몸|
pull-up|풀업|Pull-Up|등|이두,전완|맨몸|턱걸이
chin-up|친업|Chin-Up|등,이두|전완|맨몸|턱걸이
assisted-pull-up|어시스트 풀업|Assisted Pull-Up|등|이두,전완|머신|보조 턱걸이
lat-pulldown|랫 풀다운|Lat Pulldown|등|이두,전완|케이블|렛풀다운
wide-lat-pulldown|와이드 그립 랫 풀다운|Wide Grip Lat Pulldown|등|이두,전완|케이블|
straight-arm-pulldown|스트레이트 암 풀다운|Straight Arm Pulldown|등|삼두|케이블|암 풀다운
barbell-row|바벨 로우|Barbell Row|등|이두,전완,허리|바벨|벤트오버 로우
pendlay-row|펜들레이 로우|Pendlay Row|등|이두,허리|바벨|
dumbbell-row|원암 덤벨 로우|One Arm Dumbbell Row|등|이두,전완|덤벨|덤벨 로우
chest-supported-row|체스트 서포티드 로우|Chest Supported Row|등|어깨,이두|덤벨|
cable-row|시티드 케이블 로우|Seated Cable Row|등|이두,어깨|케이블|시티드로우
machine-row|머신 로우|Machine Row|등|이두,어깨|머신|
t-bar-row|티바 로우|T-Bar Row|등|이두,허리|바벨|T바
overhead-press|오버헤드 프레스|Barbell Overhead Press|어깨|삼두,복근|바벨|밀리터리 프레스
dumbbell-shoulder-press|덤벨 숄더 프레스|Dumbbell Shoulder Press|어깨|삼두|덤벨|
machine-shoulder-press|머신 숄더 프레스|Machine Shoulder Press|어깨|삼두|머신|
arnold-press|아놀드 프레스|Arnold Press|어깨|삼두|덤벨|
lateral-raise|덤벨 레터럴 레이즈|Dumbbell Lateral Raise|어깨|등|덤벨|사이드 레터럴
cable-lateral-raise|케이블 레터럴 레이즈|Cable Lateral Raise|어깨|등|케이블|
front-raise|덤벨 프론트 레이즈|Dumbbell Front Raise|어깨|등|덤벨|
rear-delt-fly|덤벨 리버스 플라이|Dumbbell Reverse Fly|어깨|등|덤벨|리어 델트
reverse-pec-deck|리버스 펙덱 플라이|Reverse Pec Deck Fly|어깨|등|머신|리어 델트
face-pull|페이스 풀|Face Pull|어깨,등|이두|케이블|
shrug|덤벨 슈러그|Dumbbell Shrug|등|전완|덤벨|승모
barbell-curl|바벨 컬|Barbell Curl|이두|전완|바벨|
dumbbell-curl|덤벨 컬|Dumbbell Curl|이두|전완|덤벨|
hammer-curl|해머 컬|Hammer Curl|이두,전완||덤벨|
incline-dumbbell-curl|인클라인 덤벨 컬|Incline Dumbbell Curl|이두|전완|덤벨|
preacher-curl|프리처 컬|Preacher Curl|이두|전완|바벨|스캇 컬
cable-curl|케이블 컬|Cable Curl|이두|전완|케이블|
rope-pushdown|로프 푸시다운|Rope Triceps Pushdown|삼두||케이블|트라이셉스 익스텐션
bar-pushdown|바 푸시다운|Straight Bar Triceps Pushdown|삼두||케이블|
overhead-extension|덤벨 오버헤드 익스텐션|Dumbbell Overhead Triceps Extension|삼두||덤벨|
skull-crusher|라잉 트라이셉스 익스텐션|Skull Crusher|삼두||바벨|스컬크러셔
triceps-kickback|덤벨 킥백|Dumbbell Triceps Kickback|삼두||덤벨|
wrist-curl|리스트 컬|Wrist Curl|전완||덤벨|손목 컬
back-squat|바벨 스쿼트|Barbell Back Squat|대퇴사두,둔근|햄스트링,복근,허리|바벨|백스쿼트
front-squat|프론트 스쿼트|Front Squat|대퇴사두|둔근,복근|바벨|
goblet-squat|고블릿 스쿼트|Goblet Squat|대퇴사두,둔근|복근|케틀벨|
bodyweight-squat|맨몸 스쿼트|Bodyweight Squat|대퇴사두,둔근|복근|맨몸|
smith-squat|스미스 머신 스쿼트|Smith Machine Squat|대퇴사두,둔근|햄스트링|스미스머신|
hack-squat|핵 스쿼트|Hack Squat|대퇴사두|둔근|머신|
leg-press|레그 프레스|Leg Press|대퇴사두,둔근|햄스트링|머신|
leg-extension|레그 익스텐션|Leg Extension|대퇴사두||머신|
seated-leg-curl|시티드 레그 컬|Seated Leg Curl|햄스트링||머신|
lying-leg-curl|라잉 레그 컬|Lying Leg Curl|햄스트링||머신|
dumbbell-lunge|덤벨 런지|Dumbbell Lunge|대퇴사두,둔근|햄스트링,복근|덤벨|
reverse-lunge|리버스 런지|Reverse Lunge|둔근,대퇴사두|햄스트링|맨몸|
bulgarian-split-squat|불가리안 스플릿 스쿼트|Bulgarian Split Squat|대퇴사두,둔근|햄스트링|덤벨|
step-up|덤벨 스텝업|Dumbbell Step-Up|둔근,대퇴사두|햄스트링|덤벨|
deadlift|컨벤셔널 데드리프트|Conventional Deadlift|둔근,햄스트링,허리|등,전완,대퇴사두|바벨|데드
sumo-deadlift|스모 데드리프트|Sumo Deadlift|둔근,대퇴사두|햄스트링,등,전완|바벨|
romanian-deadlift|루마니안 데드리프트|Romanian Deadlift|햄스트링,둔근|허리,전완|바벨|RDL
dumbbell-rdl|덤벨 루마니안 데드리프트|Dumbbell Romanian Deadlift|햄스트링,둔근|허리,전완|덤벨|RDL
hip-thrust|바벨 힙 쓰러스트|Barbell Hip Thrust|둔근|햄스트링|바벨|
glute-bridge|글루트 브리지|Glute Bridge|둔근|햄스트링|맨몸|힙브릿지
hip-abduction|힙 어브덕션|Hip Abduction|둔근||머신|아웃타이
hip-adduction|힙 어덕션|Hip Adduction|내전근||머신|이너타이
calf-raise|스탠딩 카프 레이즈|Standing Calf Raise|종아리||머신|
seated-calf-raise|시티드 카프 레이즈|Seated Calf Raise|종아리||머신|
back-extension|백 익스텐션|Back Extension|허리,둔근|햄스트링|맨몸|하이퍼 익스텐션
kettlebell-swing|케틀벨 스윙|Kettlebell Swing|둔근,햄스트링|허리,복근|케틀벨|
crunch|크런치|Crunch|복근||맨몸|
cable-crunch|케이블 크런치|Cable Crunch|복근||케이블|
reverse-crunch|리버스 크런치|Reverse Crunch|복근||맨몸|
hanging-knee-raise|행잉 니 레이즈|Hanging Knee Raise|복근|전완|맨몸|
hanging-leg-raise|행잉 레그 레이즈|Hanging Leg Raise|복근|전완|맨몸|
ab-wheel|AB 휠 롤아웃|Ab Wheel Rollout|복근|등,어깨|기타|복근 롤러;앱 롤아웃
pallof-press|팔로프 프레스|Pallof Press|복근|어깨|케이블|
    """.trimIndent().lineSequence().map { line ->
        val fields = line.split('|')
        require(fields.size == 7)
        val (slug, nameKo, nameEn, primary, secondary) = fields
        val equipment = fields[5]
        Exercise(
            id = "gymnote-$slug", sourceId = "gymnote:$slug", nameKo = nameKo, nameEn = nameEn,
            primaryMuscle = primary, secondaryMuscle = secondary, equipment = equipment,
            category = "근력", aliases = fields[6],
            weightMode = when {
                slug == "assisted-pull-up" -> "assisted"
                equipment == "맨몸" -> "bodyweight"
                else -> "external"
            },
            createdAt = 0
        )
    }.toList()

    private val standardDatasetIds = setOf(
        "0025", "0027", "0031", "0032", "0042", "0043", "0047",
        "0150", "0178", "0201", "0251", "0276", "0289", "0294", "0313", "0334",
        "0405", "0585", "0586", "0630", "0652", "0662", "0684", "0685", "0739", "0861", "1326",
    )

    fun isStandard(row: Exercise): Boolean =
        row.sourceId?.takeIf { it.startsWith("exercises-dataset:") }
            ?.substringAfter(':') in standardDatasetIds

    fun matches(row: Exercise, query: String): Boolean = matching(query)(row)

    fun matching(query: String): (Exercise) -> Boolean {
        val rank = ranking(query)
        return { row -> rank(row) != null }
    }

    fun ranking(query: String): (Exercise) -> Int? = ExerciseSearchIndex(emptyList()).ranking(query)
}
