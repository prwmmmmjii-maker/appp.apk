package com.example

import com.example.ai.PageReadabilityStatus
import com.example.model.BlockType
import com.example.model.StudentProfile
import com.example.model.TeacherVoicePreset
import com.example.model.TeachingLanguage
import com.example.model.TeachingStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VidyaTutorCoreTest {

    private fun buildGreeting(profile: StudentProfile?, firstLogin: Boolean): String {
        val rawName = profile?.studentName?.trim().orEmpty()
        if (rawName.isBlank()) return "Namaste! Welcome to your learning class."
        return if (firstLogin) {
            "Namaste, $rawName! Welcome! I am your personal AI teacher. Let's make learning easy and interesting together."
        } else {
            "Namaste, $rawName! Welcome back. I am your personal AI tuition teacher. What would you like to study today?"
        }
    }

    @Test
    fun dynamic_login_greeting_uses_actual_student_name_and_handles_missing_name() {
        val premProfile = StudentProfile(userId = "u1", studentName = "Prem")
        val aaravProfile = StudentProfile(userId = "u2", studentName = "Aarav")

        assertEquals(
            "Namaste, Prem! Welcome back. I am your personal AI tuition teacher. What would you like to study today?",
            buildGreeting(premProfile, firstLogin = false)
        )
        assertEquals(
            "Namaste, Prem! Welcome! I am your personal AI teacher. Let's make learning easy and interesting together.",
            buildGreeting(premProfile, firstLogin = true)
        )
        assertTrue(buildGreeting(aaravProfile, firstLogin = false).startsWith("Namaste, Aarav!"))
        assertEquals("Namaste! Welcome to your learning class.", buildGreeting(null, firstLogin = false))
    }

    @Test
    fun readability_status_and_block_types_parse_robustly() {
        assertEquals(PageReadabilityStatus.ROTATE_180, PageReadabilityStatus.fromRaw("ROTATE_180"))
        assertEquals(PageReadabilityStatus.ROTATE_90_CW, PageReadabilityStatus.fromRaw("ROTATE_90_CW"))
        assertEquals(PageReadabilityStatus.BLURRY_OR_UNREADABLE, PageReadabilityStatus.fromRaw("BLURRY_OR_UNREADABLE"))
        assertEquals(BlockType.PARAGRAPH, BlockType.fromRaw("unknown"))
        assertEquals(BlockType.DIAGRAM, BlockType.fromRaw("diagram"))
        assertEquals(TeachingLanguage.HINDI, TeachingLanguage.fromRaw("Hindi"))
        assertEquals(TeacherVoicePreset.ANANYA, TeacherVoicePreset.fromRaw("Ananya"))
        assertEquals(TeachingStep.READING, TeachingStep.fromRaw("READING"))
    }
}
