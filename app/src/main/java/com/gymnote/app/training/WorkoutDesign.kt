package com.gymnote.app.training

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object WorkoutDesign {
    // 자유운동 공통 색상과 화면 좌우 여백
    val background = Color(0xFF0C0C0C)
    val text = Color.White
    val muted = Color(0xFFACACAC)
    val accent = Color(0xFFA3FF12)
    val muscleColor = Color(0xFFFF2929)
    val inset = 16.dp

    // 기록 탭 승인 시안 864px을 393dp로 환산한 카드, 글자 및 터치 영역
    val historyInset = 12.dp
    val historyTitle = 26.sp
    val historyHeaderHeight = 55.dp
    val historyTabHeight = 46.dp
    val historyTabText = 18.sp
    val historyTabMarkerWidth = 32.dp
    val historyTabMarkerHeight = 3.5.dp
    val historyTabSelected = Color(0xFF1B250E)
    val historyCalendarBackground = Color(0xFF191919)
    val historyCalendarCorner = 18.dp
    val historyCalendarInset = 9.dp
    val historyCalendarTitle = 22.sp
    val historyCalendarControl = 15.sp
    val historyWeekdayHeight = 35.dp
    val historyDayHeight = 40.dp
    val historyDayText = 17.sp
    val historyMuscleDisk = 33.dp
    val historyDot = 6.dp
    val historyLegendText = 13.sp
    val historyLegendGap = 9.dp
    val historyRowHeight = 70.dp
    val historyRatingIcon = 28.dp
    val historyRowTitle = 18.sp
    val historyRowMeta = 14.sp
    val historyIcon = 23.dp
    val historyMonthArrow = 36.dp
    val historySaturday = Color(0xFF629CFF)
    val historyPhoto = Color(0xFF8CB410)
    val historyBody = Color(0xFF00BED5)
    val historyMuscleColors = listOf(Color(0xFFCB4545), Color(0xFFC57521), Color(0xFFC7A628),
        Color(0xFF7C9F32), Color(0xFF298D52), Color(0xFF218D99))

    // 상세 기록 사진의 앞뒤 간격과 요약 4열, 세트 원, 썸네일 크기
    val historyDetailBodyFraction = .68f
    val historyDetailBodyMax = 360.dp
    val historyDetailBodyGap = 28.dp
    val historyDetailMetricHeight = 78.dp
    val historyDetailMetricText = 24.sp
    // 요약 숫자와 같은 기준선에 놓이는 단위는 숫자 크기의 65%를 사용한다.
    const val historyDetailUnitFraction = .65f
    val historyDetailUnit = 13.sp
    val historyDetailMetricMin = 10.sp
    val historyDetailLabel = 12.sp
    val historyDetailStar = 15.dp
    val historyDetailYellow = Color(0xFFFFD850)
    val historyDetailSet = 42.dp
    val historyDetailThumb = 88.dp
    val historyDetailExerciseGap = 19.dp

    // 제목 줄과 아이콘
    val headerHeight = 54.dp
    val titleSize = 22.sp
    val titleWeight = FontWeight.Bold
    val touchSize = 48.dp
    val iconSize = 21.dp
    val iconStroke = 2.6.dp
    val dotsSize = 20.dp

    // 전면·후면 모델 높이, 간격과 그림 원본의 공통 크롭 좌표
    val bodyHeight = 292.dp
    val bodyGap = 12.dp
    val bodyTop = 6.dp
    val bodyBottom = 8.dp
    // 승인 이미지의 전·후면을 같은 투영 크기로 잘라 표시한다.
    val bodyFrontLeft = 218f
    val bodyBackLeft = 863f
    val bodyCropTop = 18f
    val bodyCropWidth = 395f
    val bodyCropHeight = 1043f
    val compactBodyHeight = 170.dp
    val noteSize = 11.sp

    // 운동 목록의 세트 수, 사진과 운동 이름
    val cardBackground = Color(0xFF191919)
    val cardBorder = Color(0xFF2C2C2C)
    val cardBorderWidth = 1.dp
    val rowCorner = 11.dp
    val cardInset = 9.dp
    val cardContentInset = 6.dp
    val cardVerticalPadding = 3.dp
    val rowHeight = 60.dp
    val rowSpacing = 8.dp
    // 운동 목록에서는 세트 개수에 따라 숫자와 썸네일 구분선만 강조한다.
    val setCountLow = Color(0xFF91AD65)
    val setCountMedium = Color(0xFF9AD63B)
    val countWidth = 46.dp
    val countSize = 21.sp
    val countWeight = FontWeight.ExtraBold
    val countLabelSize = 11.sp
    val thumbnail = 60.dp
    val dividerGap = 10.dp
    val dividerWidth = 1.dp
    val dividerHeight = 34.dp
    val textGap = 13.dp
    // 테두리와 연결된 밝은 무채색만 ZIP 썸네일에서 부드럽게 제거한다.
    const val backdropMin = 235
    const val backdropSolid = 250
    const val backdropMaxChroma = 12
    val exerciseSize = 20.sp
    val muscleSize = 15.sp
    val exerciseWeight = FontWeight.Bold
    val muscleLabelGap = 2.dp

    // 하단 동작 버튼
    val buttonHeight = 54.dp
    val buttonCorner = 13.dp
    val buttonBottom = 16.dp
    val buttonTop = 8.dp
    val buttonGap = 14.dp
    val buttonIconGap = 8.dp
    val buttonSize = 19.sp
    val buttonWeight = FontWeight.ExtraBold

    // 홈 진행 바는 원본 폭 대비 약 18% 높이로 배치한다.
    val homeWorkoutBarHeight = 68.dp
    val homeWorkoutBarInset = 13.dp
    val homeWorkoutLogo = 32.dp
    val homeWorkoutGap = 8.dp
    val homeWorkoutIcon = 24.dp

    // 승인한 운동 중단 창의 아이콘, 제목, 본문 및 오른쪽 동작 간격
    const val stopDialogWidthFraction = .84f
    const val stopDialogDim = .65f
    val stopDialogMaxWidth = 460.dp
    val stopDialogBackground = Color(0xFF151515)
    val stopDialogBodyColor = Color(0xFFD4D4D4)
    val stopDialogYellow = Color(0xFFFFCF10)
    val stopDialogIconCorner = 4.dp
    val stopDialogActionWidth = 58.dp
    val stopDialogCorner = 30.dp
    val stopDialogInset = 23.dp
    val stopDialogIcon = 18.dp
    val stopDialogTitleGap = 14.dp
    val stopDialogBodyGap = 15.dp
    val stopDialogActionGap = 18.dp
    val stopDialogButtonGap = 16.dp
    val stopDialogTitle = 25.sp
    val stopDialogBody = 16.sp
    val stopDialogLine = 23.sp
    val stopDialogButton = 17.sp

    // 완료 화면. 승인 시안의 가로 비율을 기준으로 한 글자·아이콘·메모·버튼 크기
    val completionTop = 38.dp
    val completionTitleGap = 18.dp
    val completionHeading = 35.sp
    val completionName = 32.sp
    val completionGap = 10.dp
    val completionInfoGap = 17.dp
    val completionInfoText = 15.sp
    val completionIcon = 22.dp
    val completionTouch = 48.dp
    val completionRatingGap = 26.dp
    val completionRatingSpacing = 6.dp
    val completionStarTouch = 49.dp
    val completionStarPadding = 4.dp
    val completionMemoText = 18.sp
    val completionMemoMin = 210.dp
    const val completionMemoHeightFraction = .40f
    val completionMemoInset = 13.dp
    val completionMemoBackground = Color(0xFF161616)
    val completionBorder = Color(0xFF484848)
    val completionCorner = 14.dp
    val completionButtonHeight = 55.dp
    val completionButtonText = 22.sp
    val completionButtonsBottom = 22.dp

    // 자유운동 시작 확인 창의 모서리와 내부 간격
    val startDialogCorner = 24.dp
    val startDialogPadding = 24.dp
    val startDialogGap = 18.dp

    // 운동량 기준. 세트 하나를 1점으로 두고 반복 수에 비례해 더한다.
    // 같은 운동량에서 보조근은 주동근보다 낮은 투명도로 표시한다.
    // 입력한 운동량은 시작 전에도 표시하고, 완료한 세트는 추가로 반영한다.
    const val completedSetLoad = 1f
    const val repetitionsPerPoint = 10f
    // 세트 중량 × 반복을 kg 기준으로 합산한 값의 가중치
    const val volumeKgRepsPerPoint = 350f
    const val lightLoad = 3f
    const val mediumLoad = 8f
    const val fullLoad = 12f
    const val minimumAlpha = 0.15f
    const val lightAlpha = 0.25f
    const val mediumAlpha = 0.52f
    const val maxAlpha = 0.88f
    const val secondaryWeight = 0.55f
}
