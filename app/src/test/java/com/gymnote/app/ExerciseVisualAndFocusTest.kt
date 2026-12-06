package com.gymnote.app

import com.gymnote.app.data.Exercise
import com.gymnote.app.training.ExercisePosterMatte
import com.gymnote.app.training.matchesPickerMuscle
import org.junit.Assert.*
import org.junit.Test

class ExerciseVisualAndFocusTest {
    @Test
    fun muscleFilterUsesPrimaryFocusAndKeepsCustomChoices() {
        val shoulder = Exercise(nameKo = "덤벨 시티드 숄더 프레스", primaryMuscle = "어깨", secondaryMuscle = "등 상부,삼두")
        val deadBug = Exercise(nameKo = "데드버그", primaryMuscle = "복근", secondaryMuscle = "고관절 굴곡근,허리")
        val latPulldown = Exercise(nameKo = "랫 풀다운", primaryMuscle = "광배근", secondaryMuscle = "이두,후면 삼각근")
        val squat = Exercise(nameKo = "바벨 스쿼트", primaryMuscle = "둔근", secondaryMuscle = "대퇴사두,종아리,코어")
        assertTrue(shoulder.matchesPickerMuscle("어깨"))
        assertFalse(shoulder.matchesPickerMuscle("등"))
        assertTrue(deadBug.matchesPickerMuscle("복근"))
        assertFalse(deadBug.matchesPickerMuscle("등"))
        assertTrue(latPulldown.matchesPickerMuscle("등"))
        assertFalse(latPulldown.matchesPickerMuscle("이두"))
        assertTrue(squat.matchesPickerMuscle("대퇴사두", "대퇴사두,둔근"))
        assertFalse(squat.matchesPickerMuscle("종아리", "대퇴사두,둔근"))
        assertFalse(squat.copy(custom = true).matchesPickerMuscle("대퇴사두", "대퇴사두,둔근"))
    }

    @Test
    fun representativeMatteRemovesExteriorAndMachineOpeningWithoutRemovingWhiteHandle() {
        val width = 32
        val white = 0xFFFFFFFF.toInt()
        val dark = 0xFF33383D.toInt()
        val rim = 0xFFE6E6E6.toInt()
        val pixels = IntArray(width * width) { white }
        fun fill(x: IntRange, y: IntRange, color: Int) {
            for (row in y) for (column in x) pixels[row * width + column] = color
        }
        fill(5..25, 5..25, dark)
        fill(9..19, 9..18, white)
        fill(10..12, 21..22, white)
        fill(4..4, 11..16, rim)
        assertTrue(ExercisePosterMatte.apply(pixels, width, width, enclosed = true))
        assertEquals(0, pixels[0])
        assertEquals(0, pixels[13 * width + 14])
        assertEquals(white, pixels[21 * width + 11])
        assertEquals(dark, pixels[6 * width + 6])
        assertTrue((pixels[12 * width + 4] ushr 24) in 1..220)
    }

    @Test
    fun existingTransparentArtAndNonStudioPhotosAreKept() {
        val transparent = IntArray(16 * 16) { 0x00000000 }
        val photo = IntArray(16 * 16) { 0xFFBBA883.toInt() }
        assertFalse(ExercisePosterMatte.apply(transparent, 16, 16, enclosed = true))
        assertFalse(ExercisePosterMatte.apply(photo, 16, 16, enclosed = true))
    }
}
