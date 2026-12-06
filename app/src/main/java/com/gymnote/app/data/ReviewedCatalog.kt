package com.gymnote.app.data

internal data class ReviewedExercise(
    val id: String, val name: String, val english: String, val category: String, val equipment: String,
    val primary: String, val secondary: String, val mode: String, val aliases: List<String>,
    val instructionsKo: String, val instructionsEn: String,
) {
    fun asEntry(previous: DatasetEntry?, starter: Exercise?): DatasetEntry {
        val original = previous?.exercise ?: starter
        val row = (original ?: Exercise(id = id, sourceId = "gymnote-reviewed:${id.removePrefix("gymnote-")}",
            nameKo = name, nameEn = english, createdAt = 0)).copy(
            nameKo = name, category = category, equipment = equipment, primaryMuscle = primary,
            secondaryMuscle = secondary, weightMode = mode,
            aliases = listOfNotNull(original?.aliases, original?.nameKo, english)
                .plus(aliases).filter { it.isNotBlank() && it != name }.distinct().joinToString("; "),
        )
        val entry = previous ?: DatasetEntry(id, row, category, category, equipment, primary, primary,
            secondary.split(","), primary, instructionsEn, instructionsKo)
        return entry.copy(exercise = row, category = category, equipment = equipment,
            filterMuscles = primary, instructionsEn = instructionsEn, instructionsKo = instructionsKo)
    }
}

// App-reviewed entries are kept separate from the pinned upstream catalogue and its media pack.
internal val reviewedExercises = """
gymnote-negative-pull-up|네거티브 풀업|Negative Pull-Up|등|맨몸|광배근|이두,전완,능형근|bodyweight|네거티브 턱걸이|발판을 딛고 턱을 바 위에 둡니다. / 발판에서 발을 떼고 어깨를 안정시킨 채 팔을 천천히 폅니다. / 발판을 다시 딛고 시작 자세로 돌아갑니다.|Use a step to start with your chin above the bar. / Lift your feet and lower under control until your arms extend. / Step back up to reset.
gymnote-dumbbell-squeeze-press|덤벨 스퀴즈 벤치 프레스|Dumbbell Squeeze Bench Press|가슴|덤벨|대흉근|삼두,전면 삼각근|external|덤벨 스퀴즈 프레스|벤치에 누워 가슴 위에서 덤벨을 맞댑니다. / 두 덤벨을 서로 누른 채 가슴 쪽으로 내립니다. / 덤벨을 맞댄 상태로 위로 밉니다.|Lie on a bench and touch the dumbbells together above your chest. / Squeeze them together as you lower them. / Press up without separating them.
gymnote-reverse-v-squat|리버스 V 스쿼트|Reverse V-Squat|하체|머신|둔근,대퇴사두|햄스트링,내전근|external|리버스 브이 스쿼트|머신 안쪽을 바라보고 어깨를 패드 아래에 댑니다. / 손잡이를 잡고 무릎과 엉덩이를 굽혀 내려갑니다. / 발판을 밀어 무릎과 엉덩이를 펴며 올라옵니다.|Face into the machine with your shoulders against the pads. / Hold the handles and bend your knees and hips to squat. / Push the platform away to stand.
exercises-dataset:0019|머신 딥스|Machine Assisted Dip|삼두|보조 머신|삼두,대흉근|전면 삼각근|assisted|어시스티드 머신 딥스; 보조 딥스|보조 중량을 고르고 양손으로 손잡이를 잡은 뒤 무릎을 보조 패드에 올립니다. / 상체를 안정시킨 상태에서 팔꿈치를 굽혀 몸을 내립니다. / 손잡이를 밀어 몸을 들어 올립니다.|Select the assistance and place your knees on the support pad, holding the bars. / Lower by bending your elbows. / Press through the bars to raise your body.
exercises-dataset:0579|머신 랫 풀다운|Machine Lat Pulldown|등|머신|광배근|이두,능형근,전완|external|레버 랫 풀다운|시트 높이를 조절하고 허벅지를 패드 아래에 고정합니다. / 머신의 레버 손잡이를 잡고 팔꿈치를 아래로 내려 손잡이를 가슴 쪽으로 당깁니다. / 상체를 유지하며 팔을 천천히 폅니다.|Adjust the seat and secure your thighs beneath the pad. / Pull the lever handles toward your chest by driving your elbows down. / Let the handles rise under control.
gymnote-seated-machine-low-row|머신 시티드 로우 로우|Seated Machine Low Row|등|머신|광배근|이두,능형근,대원근|external|머신 로우 로우; 시티드 머신 로우 로우|시트에 앉아 낮은 위치의 레버 손잡이를 잡습니다. / 상체를 고정한 채 팔꿈치를 몸 옆에서 뒤로 보내 손잡이를 허리 쪽으로 당깁니다. / 팔을 천천히 펴서 레버를 되돌립니다.|Sit and grasp the low lever handles. / Keeping your torso steady, drive your elbows back and pull toward your waist. / Return slowly.
gymnote-standing-machine-low-row|머신 스탠딩 로우 로우|Standing Machine Low Row|등|머신|광배근|이두,능형근,대원근|external|스탠딩 머신 로우 로우|머신 앞에 서서 낮은 레버 손잡이를 잡고 무릎을 살짝 굽힙니다. / 상체 각도를 유지하며 팔꿈치를 뒤로 보내 손잡이를 허리 쪽으로 당깁니다. / 몸을 흔들지 않고 팔을 폅니다.|Stand at the machine and hold the low lever handles with your knees slightly bent. / Keep your torso steady and pull toward your waist. / Extend your arms without swinging.
gymnote-machine-bent-over-lateral-raise|머신 벤트오버 레터럴 레이즈|Machine Bent-Over Lateral Raise|어깨|머신|후면 삼각근|승모근,능형근|external|플레이트 머신 벤트오버 레터럴 레이즈|전용 원판 장착형 머신의 가슴 지지대에 가슴을 댑니다. / 팔꿈치를 살짝 굽혀 손잡이를 양옆으로 벌립니다. / 어깨를 으쓱하지 않고 천천히 되돌립니다.|Rest your chest on the plate-loaded machine's support. / With elbows slightly bent, move the handles out to both sides. / Return slowly without shrugging.
gymnote-overhead-press|바벨 스탠딩 숄더 프레스|Standing Barbell Shoulder Press|어깨|바벨|전면 삼각근,측면 삼각근|삼두,승모근|external|스탠딩 바벨 숄더 프레스; 바벨 밀리터리 프레스|서서 바벨을 쇄골 앞에 받칩니다. / 몸통을 고정하고 바벨을 머리 위로 밉니다. / 바벨을 천천히 쇄골 앞으로 내립니다.|Stand with the bar at the front of your shoulders. / Brace and press it overhead. / Lower it to the front of your shoulders under control.
exercises-dataset:0003|바이시클 크런치|Bicycle Crunch|복근|맨몸|복직근,복사근|고관절 굴곡근|bodyweight|바이시클 싯업|등을 대고 누워 무릎을 들어 굽힙니다. / 한쪽 다리를 펴면서 몸통을 반대쪽 무릎으로 돌립니다. / 목을 당기지 않고 양쪽을 번갈아 반복합니다.|Lie on your back with your knees raised and bent. / Extend one leg while rotating your torso toward the opposite knee. / Alternate sides without pulling on your neck.
gymnote-band-assisted-dip|밴드 어시스티드 딥스|Band Assisted Dip|가슴·삼두|밴드|대흉근,삼두|전면 삼각근|assisted|밴드 보조 딥스|딥스 바에 보조 밴드를 고정하고 무릎을 밴드에 올립니다. / 바를 잡고 팔꿈치를 굽혀 몸을 내립니다. / 바를 밀어 몸을 들어 올립니다.|Secure an assistance band to the dip bars and rest your knees on it. / Grip the bars and bend your elbows to lower. / Press through the bars to rise.
exercises-dataset:0756|스미스 머신 힙 쓰러스트|Smith Machine Hip Thrust|둔근|스미스머신|대둔근|햄스트링,내전근|external|스미스 힙 쓰러스트; 스미스 머신 힙 스러스트|등 위쪽을 벤치에 대고 패드를 댄 바를 골반 위에 놓습니다. / 발바닥으로 바닥을 밀어 엉덩이를 들어 올립니다. / 허리를 꺾지 않고 골반을 천천히 내립니다.|Support your upper back on a bench and place the padded bar across your hips. / Drive through your feet to lift your hips. / Lower under control without arching your lower back.
gymnote-assisted-pull-up|어시스티드 머신 풀업|Machine Assisted Pull-Up|등|보조 머신|광배근|이두,전완,능형근|assisted|머신 어시스티드 풀업; 보조 머신 풀업|보조 중량을 고르고 손잡이를 잡은 뒤 무릎을 보조 패드에 올립니다. / 팔꿈치를 아래로 당겨 턱을 손잡이 높이 위로 올립니다. / 어깨를 안정시키고 천천히 내립니다.|Choose the assistance, grip the bars, and place your knees on the pad. / Pull your elbows down to raise your chin above the handles. / Lower under control.
gymnote-ez-bar-lying-triceps-extension|EZ바 라잉 트라이셉스 익스텐션|EZ-Bar Lying Triceps Extension|삼두|EZ바|삼두|전완|external|EZ바 스컬 크러셔; 이지바 라잉 트라이셉스 익스텐션|벤치에 누워 EZ바를 어깨 위로 들어 올립니다. / 상완을 고정하고 팔꿈치를 굽혀 바를 이마 쪽으로 내립니다. / 팔꿈치를 펴서 시작 자세로 돌아갑니다.|Lie on a bench and hold the EZ bar above your shoulders. / Keep your upper arms steady and lower the bar toward your forehead by bending your elbows. / Extend your elbows to return.
exercises-dataset:0194|케이블 로프 오버헤드 트라이셉스 익스텐션|Cable Rope Overhead Triceps Extension|삼두|케이블|삼두|전완|external|케이블 로프 트라이셉 익스텐션|풀리에 로프를 연결하고 머신을 등집니다. / 양손으로 로프를 잡고 팔꿈치를 굽혀 손을 머리 뒤로 보냅니다. / 상완을 고정하고 팔꿈치를 펴 로프를 머리 위로 밉니다.|Attach a rope and face away from the pulley. / Hold both ends and bend your elbows to bring your hands behind your head. / Keep your upper arms steady and extend overhead.
exercises-dataset:0188|케이블 크로스오버 플라이|Cable Crossover Fly|가슴|케이블|대흉근|전면 삼각근|external|미들 케이블 크로스오버; 케이블 미들 플라이|양쪽 풀리를 가슴 높이에 맞추고 가운데에 섭니다. / 팔꿈치를 살짝 굽힌 채 양손을 가슴 앞으로 모읍니다. / 상체를 고정하고 양팔을 천천히 벌립니다.|Set both pulleys at chest height and stand in the center. / With elbows slightly bent, bring the handles together in front of your chest. / Open your arms slowly.
gymnote-high-to-low-cable-crossover|케이블 크로스오버 하이 플라이|High-to-Low Cable Crossover Fly|가슴|케이블|대흉근 하부|전면 삼각근|external|하이 투 로우 케이블 크로스오버|양쪽 풀리를 어깨보다 높은 곳에 놓고 한 발 앞으로 나옵니다. / 팔꿈치를 살짝 굽혀 양손을 아래쪽과 몸 앞쪽으로 모읍니다. / 케이블에 끌리지 않도록 천천히 팔을 벌립니다.|Set both pulleys above shoulder level and step forward. / With elbows slightly bent, bring the handles down and together in front of you. / Return slowly under control.
gymnote-t-bar-machine-deadlift|티바로우 머신 데드리프트|T-Bar Row Machine Deadlift|하체|머신|둔근,햄스트링,대퇴사두|척추기립근,전완|external|티바 머신 데드리프트; 티바 로우 머신 데드리프트|머신 손잡이 앞에 서서 고관절과 무릎을 굽혀 손잡이를 잡습니다. / 팔을 편 채 발로 바닥을 밀어 고관절과 무릎을 폅니다. / 고관절과 무릎을 굽혀 손잡이를 천천히 내립니다.|Stand at the handles and bend at your hips and knees to grasp them. / Keep your arms straight and extend your hips and knees to stand. / Bend at the hips and knees to lower.
gymnote-plank|플랭크|Plank|복근|맨몸|복직근,복횡근|복사근,둔근,어깨|bodyweight|프론트 플랭크; 포어암 플랭크|팔꿈치를 어깨 아래에 두고 전완과 발끝으로 몸을 지탱합니다. / 복부와 둔근에 힘을 주어 몸을 일직선으로 유지합니다. / 호흡을 유지하다가 무릎을 내려 마칩니다.|Place your elbows beneath your shoulders and support yourself on your forearms and toes. / Brace your abs and glutes to keep your body in a straight line. / Breathe steadily and lower your knees to finish.
gymnote-plate-loaded-shoulder-press|플레이트 숄더 프레스|Plate-Loaded Shoulder Press|어깨|머신|전면 삼각근,측면 삼각근|삼두,승모근|external|플레이트 로드 숄더 프레스; 원판 장착형 숄더 프레스|원판을 머신에 장착하고 손잡이가 어깨 높이에 오도록 시트를 조절합니다. / 등을 등받이에 댄 채 레버 손잡이를 위쪽으로 밉니다. / 레버를 어깨 높이까지 천천히 내립니다.|Load plates onto the machine and set the handles at shoulder height. / Keep your back on the pad and press the lever handles upward. / Lower to shoulder height under control.
""".trimIndent().lineSequence().map { line ->
    val fields = line.split('|')
    check(fields.size == 11)
    ReviewedExercise(fields[0], fields[1], fields[2], fields[3], fields[4], fields[5], fields[6],
        fields[7], fields[8].split("; "), fields[9].replace(" / ", "\n"), fields[10].replace(" / ", "\n"))
}.toList()

internal val reviewedExistingAliases = mapOf(
    "인클라인 체스트 프레스" to "exercises-dataset:1299",
    "스미스 밀리터리 프레스" to "exercises-dataset:0774",
    "머신 리버스 플라이" to "exercises-dataset:0602",
    "덤벨 리어 델트 레이즈" to "exercises-dataset:2292",
    "덤벨 컨벤셔널 데드리프트" to "exercises-dataset:0300",
    "이지바 바이셉 컬" to "exercises-dataset:0447",
)

internal val reviewedCsvTargets = reviewedExercises.associate { it.name to it.id } +
    mapOf(
        "머신 로우 로우" to "gymnote-seated-machine-low-row",
        "바벨 숄더 프레스" to "gymnote-overhead-press",
        "케이블 로프 트라이셉 익스텐션" to "exercises-dataset:0194",
    ) + reviewedExistingAliases
