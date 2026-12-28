package com.pratham.cloudstorage

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class SmallThingsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun reportsAreRememberedWithHowTheyEnded() {
        val file = File(folder.root, "deep/history.list"); val history = ReportHistory(file)
        assertEquals(emptyList(), history.all())
        for (n in 1..130) history.put(MadeReport("%032x".format(n), "Couldn't open $n", n.toLong(), "words\n“$n”".takeIf { n % 2 == 0 }, MadeReport.State.WAITING))
        assertEquals(100, history.all().size); assertEquals(130L, history.all().first().at)
        history.became("%032x".format(130), MadeReport.State.SENT); history.became("unknown", MadeReport.State.SENT)
        val again = ReportHistory(file).all(); assertEquals(MadeReport.State.SENT, again[0].state); assertEquals("words\n“130”", again[0].note); assertEquals(1, again.count { it.state == MadeReport.State.SENT })
        history.put(again[5].copy(state = MadeReport.State.NOT_SENT)); assertEquals(100, history.all().size); assertEquals(MadeReport.State.NOT_SENT, history.all()[5].state)
        file.writeText("broken"); assertEquals(emptyList(), history.all())
        history.put(again[0]); assertEquals(1, history.all().size)
    }

    @Test fun passwordsAreJudgedKindly() {
        fun of(text: String, name: String = "") = PasswordStrength.of(text, name)
        assertEquals(PasswordStrength.TOO_SHORT, of("Ab1!xyz"))
        for (weak in listOf("password", "Password1!", "aaaaaaaaaaaa", "12345678", "sunshine", "maya2024")) assertEquals(PasswordStrength.WEAK, of(weak, "Maya"), weak)
        for (good in listOf("Tr4velling!", "mountainlake", "river7stone")) assertEquals(PasswordStrength.GOOD, of(good), good)
        for (strong in listOf("calm-river-lamp-581", "correct horse battery staple")) assertEquals(PasswordStrength.STRONG, of(strong), strong)
    }
}
