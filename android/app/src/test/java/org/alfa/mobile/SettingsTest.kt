package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Test

class SettingsTest {
    @Test fun picksTheBestModelThatCanRun() {
        val s = Sample(work = Work.FIX)
        assertEquals(Model.CODE, s.chosen)
        assertFalse(s.why.contains("یەکەم هەڵبژاردە"))
        val second = s.flip(Model.CODE)
        assertEquals(Model.DEEP, second.chosen)
        assertTrue(second.why.contains("یەکەم هەڵبژاردە"))
        assertEquals("ناچالاک", second.state(Model.CODE))
        assertEquals(s, second.flip(Model.CODE))
        val small = s.copy(memory = 2f)
        assertEquals(Model.FAST, small.chosen)
        assertEquals("جێی نابێتەوە", small.state(Model.DEEP))
        // nothing suitable: it asks, it does not go outside by itself
        val none = s.copy(work = Work.PICTURE, memory = 2f)
        assertNull(none.chosen)
        assertTrue(none.why.contains("دەپرسێت"))
    }

    @Test fun onlyInstalledModelsAreUsed() {
        val s = Sample(work = Work.QUESTION).flip(Model.FAST)
        assertEquals(Model.CODE, s.chosen)
        assertEquals(Model.SORANI, s.copy(have = s.have + Model.SORANI).chosen)
        var r = Sample()
        val seen = List(r.have.size + 1) { r = r.role(0); r.roles[0] }
        assertEquals(r.have + null, seen)
    }

    @Test fun nothingIsConnectedAtFirst() {
        val s = Sample()
        assertTrue(s.providers.isEmpty())
        assertEquals(Outside.ASK, s.outside)
        assertEquals(listOf(3, 1), s.provider(3).provider(0).provider(1).provider(0).providers)
    }

    @Test fun limitsAndSwitches() {
        assertEquals(1, Sample().more(-9).agents)
        assertEquals(MAX_AGENTS, Sample().more(9).agents)
        val s = Sample().switch(0)
        assertFalse(s.switches[0])
        assertEquals(SWITCHES.drop(1).map { it.on }, s.switches.drop(1))
    }

    @Test fun survivesRecreation() {
        assertEquals(Sample(), decodeSample(Sample().encode()))
        val s = Sample(Tab.AGENTS, Model.entries, setOf(Model.SEE), 4.5f, Work.PROJECT, Outside.NEVER, listOf(5, 0), 0, Power.FULL, 40, 5, true).role(1).switch(7)
        assertEquals(s, decodeSample(s.encode()))
        assertNull(decodeSample(emptyList()))
    }

    @Test fun measurementScore() {
        assertEquals(100, Measured(3.0, 30.0, 120).score)
        assertEquals(0, Measured(0.0, 0.0, 0).score)
        assertTrue(Measured(1.0, 7.0, 60).advice.contains("کۆدنووس"))
    }
}
