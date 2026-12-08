package com.gymnote.app.metrics

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object StatsDesign {
    // 참고 화면에 비례한 제목, 범례와 섹션 간격
    val inset = 20.dp
    val title = 24.sp
    val heading = 22.sp
    val body = 17.sp
    val axis = 15.sp
    val compactAxis = 14.sp
    val compactAxisSlot = 33.dp
    val axisTick = 13.sp
    val legend = 16.sp
    val tooltipText = 17.sp
    val sectionGap = 54.dp
    val contentGap = 10.dp
    val chartGap = 18.dp
    val legendGap = 21.dp
    val sheetRow = 52.dp
    val selectorHeight = 44.dp
    val touch = 48.dp
    val corner = 8.dp
    val arrow = 12.dp

    // 작은 카드에 넣지 않는 그래프의 너비 대비 높이와 막대·선 두께
    const val anatomyRatio = .76f
    const val chartRatio = .55f
    const val periodRatio = .52f
    const val barsRatio = .59f
    const val radarRatio = .95f
    val minChart = 165.dp
    val maxChart = 350.dp
    val chartTop = 26.dp
    val axisFooter = 48.dp
    val fatigueThumb = 22.dp
    const val fatigueLookbackHours = 168L
    val lineWidth = 3.dp
    val plotInset = 10.dp
    val trendInset = 2.dp
    val trendOutset = 12.dp
    val barsAxis = 35.dp
    val deltaBar = 21.dp
    val trendBar = 15.dp
    val point = 5.dp
    val legendLine = 23.dp
    val tooltipWidth = 108.dp
    val tooltipHeight = 68.dp
    val dash = 7.dp

    // 앱 라임과 별도로 증가·감소 및 지표별 색상을 고정한다.
    val background = Color(0xFF121212)
    val text = Color(0xFFF6F6F6)
    val muted = Color(0xFFABABAB)
    val divider = Color(0xFF363636)
    val lime = Color(0xFFA3FF12)
    val bodyPart = Color(0xFF9CCC6D)
    val green = Color(0xFF23D869)
    val red = Color(0xFFF04B4B)
    val yellow = Color(0xFFF5CC57)
    val orange = Color(0xFFF28C35)
    val previousWeekOrange = orange.copy(alpha = .4f)
    val blue = Color(0xFF55A9F5)
    val tooltip = Color(0xFF334651)

    // 신체 기록과 상세 통계 카드의 숫자, 단위 비율 및 화면 간격
    val detailCard = Color(0xFF1C1C1C)
    val detailNested = Color(0xFF252525)
    val detailCorner = 14.dp
    val detailPadding = 13.dp
    val detailGap = 8.dp
    val detailIcon = 20.dp
    val detailArrow = 13.dp
    val detailStroke = 2.dp
    val detailNumber = 30.sp
    val detailMinNumber = 11.sp
    const val detailUnitRatio = .65f
    val statsLinkContentHeight = 36.dp
    val exerciseStatThumb = 54.dp
    val exerciseSetDisk = 36.dp
    val tileHeight = 74.dp
    val iconTileHeight = 87.dp
    val bodyTileHeight = 103.dp
    val bodyGridMin = 91.dp
    val bodyTableDate = 105.dp
    val bodyTableValue = 86.dp
    val bodyYellow = Color(0xFFF3CB46)
    val bodyGreen = Color(0xFF29CF79)
    const val measurementRatio = .60f
    val measurementAxis = 37.dp
    val measurementPoint = 4.dp
    val measurementMarker = 8.dp
    val measurementTipWidth = 145.dp
}
