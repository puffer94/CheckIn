package com.example.check_in.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The status colours the app shares with its notifications:
 * calm (time to spare), work (on shift), soon (getting close), late (past it).
 */
@Immutable
data class StatusColors(
    val calm: Color,
    val work: Color,
    val soon: Color,
    val late: Color,
    val neutral: Color,
    /** Text and icons on a button filled with one of the colours above. */
    val onStatus: Color,
)

internal val LightStatus = StatusColors(
    calm = Color(0xFF3F51B5),
    work = Color(0xFF2E7D32),
    soon = Color(0xFFB86E00),
    late = Color(0xFFC62828),
    neutral = Color(0xFF5B5D72),
    onStatus = Color(0xFFFFFFFF),
)

internal val DarkStatus = StatusColors(
    calm = Color(0xFF9FA8FF),
    work = Color(0xFF7BD08A),
    soon = Color(0xFFFFC24D),
    late = Color(0xFFFF8A80),
    neutral = Color(0xFFC3C5DD),
    onStatus = Color(0xFF11142B),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }
