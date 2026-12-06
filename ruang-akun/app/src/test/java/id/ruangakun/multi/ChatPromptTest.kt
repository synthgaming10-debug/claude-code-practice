package id.ruangakun.multi

import id.ruangakun.multi.ChatPrompt.Line
import id.ruangakun.multi.ChatPrompt.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatPromptTest {
    private val members = listOf("acc:1" to "Gemini", "acc:2" to "Gemini 2", "bot:x" to "Analis")

    @Test fun mentionsPickLongestNameAndKeepMemberOrder() {
        assertEquals(listOf("acc:2"), ChatPrompt.mentioned("@Gemini 2 tolong cek", members))
        assertEquals(listOf("acc:1", "bot:x"), ChatPrompt.mentioned("@analis dan @gemini, pendapat?", members))
        assertEquals(emptyList<String>(), ChatPrompt.mentioned("halo semua", members))
        assertEquals(emptyList<String>(), ChatPrompt.mentioned("@Geminikan", members))
    }

    @Test fun deltaSkipsOwnAndSeen() {
        val h = listOf(
            Line(1, "user", "Kamu", "Q1"), Line(2, "acc:1", "Gemini", "A1"),
            Line(3, "bot:x", "Analis", "B1"), Line(4, "user", "Kamu", "Q2"),
        )
        assertEquals(listOf(3L, 4L), ChatPrompt.delta(h, "acc:1", 1).map { it.id })
        assertEquals(listOf(1L, 3L, 4L), ChatPrompt.delta(h, "acc:1", null).map { it.id })
    }

    @Test fun webPromptHasContextAndClosingLine() {
        val p = ChatPrompt.webPrompt("Gemini", listOf("Analis"),
            listOf(Line(3, "bot:x", "Analis", "Menurutku A"), Line(4, "user", "Kamu", "Bagaimana?")), Role.RELAY)
        assertTrue(p.contains("— Analis: Menurutku A"))
        assertTrue(p.contains("— Pengguna: Bagaimana?"))
        assertTrue(p.trimEnd().endsWith(ChatPrompt.closingLine("Gemini")))
    }

    @Test fun webPromptStaysUnderBudget() {
        val long = (1..20).map { Line(it.toLong(), "user", "Kamu", "x".repeat(2000)) }
        val p = ChatPrompt.webPrompt("A", emptyList(), long, Role.ANSWER)
        assertTrue(p.length <= 6200)
        assertTrue(p.contains("Tugasmu"))
    }

    @Test fun apiMessagesMergeRolesAndEndWithUser() {
        val h = listOf(
            Line(1, "user", "Kamu", "Q1"), Line(2, "acc:1", "Gemini", "A1"),
            Line(3, "bot:x", "Analis", "B1"), Line(4, "user", "Kamu", "Q2"),
        )
        val m = ChatPrompt.apiMessages("bot:x", "Analis", "", listOf("Gemini"), h, Role.RELAY)
        assertEquals(listOf("system", "user", "assistant", "user"), m.map { it.first })
        assertTrue(m[1].second.startsWith("Pengguna: Q1\n\nGemini: A1"))
        assertTrue(m.last().second.startsWith("Pengguna: Q2"))
    }

    @Test fun endpointAndSse() {
        assertEquals("https://api.openai.com/v1/chat/completions", ChatPrompt.endpoint("https://api.openai.com/v1/"))
        assertEquals("https://x.io/chat/completions", ChatPrompt.endpoint("https://x.io/chat/completions"))
        assertEquals("Hal", ChatPrompt.sseDelta("data: {\"choices\":[{\"delta\":{\"content\":\"Hal\"}}]}"))
        assertNull(ChatPrompt.sseDelta("data: [DONE]"))
        assertNull(ChatPrompt.sseDelta(": keep-alive"))
        assertNull(ChatPrompt.sseDelta("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}"))
        assertEquals("ok", ChatPrompt.fullContent("{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"))
        assertEquals("bad key", ChatPrompt.errorMessage("{\"error\":{\"message\":\"bad key\"}}"))
    }
}
