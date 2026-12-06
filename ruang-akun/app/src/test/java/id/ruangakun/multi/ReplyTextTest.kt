package id.ruangakun.multi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyTextTest {
    @Test fun statusOnlyIsNotAnAnswer() {
        val p = ReplyText.clean("Still sending\nMessage\nMuse\nIdle\nMuse is idle")
        assertEquals("", p.text)
        assertTrue(p.busy)
        assertTrue(p.idle)
    }

    @Test fun answerKeptAndChromeStripped() {
        val p = ReplyText.clean("Muse\nThinking…\nNarasi: Di Hanyang tahun 1592,\nseorang dayang menyimpan rahasia.\nCopy\nRetry\nMuse is idle\n16:45")
        assertEquals("Narasi: Di Hanyang tahun 1592,\nseorang dayang menyimpan rahasia.", p.text)
        assertTrue(p.idle)
    }

    @Test fun busyLabelReported() {
        val p = ReplyText.clean("Ini jawaban sebagian\nMuse is working hard")
        assertEquals("Ini jawaban sebagian", p.text)
        assertTrue(p.busy)
        assertFalse(p.idle)
    }

    @Test fun ownPromptIsIgnored() {
        val prompt = "[Ruang Chat] Kamu adalah \"A\".\n\nTugasmu: jawab.\nBalas sebagai A saja."
        assertEquals("", ReplyText.clean("Tugasmu: jawab.", prompt).text)
        assertEquals("", ReplyText.clean("[Ruang Chat] Kamu adalah \"A\".", prompt).text)
        assertEquals("Halo", ReplyText.clean("Halo", prompt).text)
    }

    @Test fun normalAnswerUntouched() {
        val s = "Saya setuju.\n\nAlasannya: lebih hemat."
        assertEquals(s, ReplyText.clean(s).text)
    }
}
