package com.gekkotron.nidoo.flows

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FlowLabelCatalogTest {
    private val doc = """
        {
          "labels": [
            {"id": "hiver", "name": "Hiver", "color": "blue", "choice": "saison"},
            {"id": "ete", "name": "Été", "color": "amber", "choice": "saison"},
            {"id": "vacances", "name": "Vacances", "color": "green", "extra": 1}
          ],
          "choices": [{"id": "saison", "name": "Saison", "current": "hiver"}],
          "version": 3
        }
    """.trimIndent()

    @Test
    fun `parses the hub's catalog and ignores unknown keys`() {
        val catalog = parseFlowLabelCatalog(doc)!!
        assertEquals(
            listOf(
                FlowLabel("hiver", "Hiver", "blue", "saison"),
                FlowLabel("ete", "Été", "amber", "saison"),
                FlowLabel("vacances", "Vacances", "green"),
            ),
            catalog.labels,
        )
        assertEquals(listOf(FlowChoice("saison", "Saison", "hiver")), catalog.choices)
    }

    @Test
    fun `a hub without labels has an empty catalog`() {
        assertEquals(FlowLabelCatalog(), parseFlowLabelCatalog(null))
        assertEquals(FlowLabelCatalog(), parseFlowLabelCatalog(""))
        assertEquals(FlowLabelCatalog(), parseFlowLabelCatalog("{}"))
        assertTrue(FlowLabelCatalog().isEmpty)
    }

    @Test
    fun `a malformed document is null`() {
        assertNull(parseFlowLabelCatalog("{"))
        assertNull(parseFlowLabelCatalog("""{"labels": "x"}"""))
        assertNull(parseFlowLabelCatalog("[]"))
    }

    @Test
    fun `labels without an id or a name are dropped - a missing color is slate`() {
        val catalog = parseFlowLabelCatalog(
            """{"labels":[{"id":"","name":"x"},{"id":"a","name":""},{"id":"b","name":"B"}]}""",
        )!!
        assertEquals(listOf(FlowLabel("b", "B", "slate")), catalog.labels)
    }

    @Test
    fun `a label pointing at an unknown choice is standalone`() {
        val catalog = parseFlowLabelCatalog("""{"labels":[{"id":"a","name":"A","choice":"gone"}]}""")!!
        assertNull(catalog.choiceOf("a"))
        assertEquals(listOf("a"), catalog.standalone.map { it.id })
    }

    @Test
    fun `ordered lists each choice's labels then the standalone ones`() {
        val catalog = parseFlowLabelCatalog(
            """{"labels":[{"id":"v","name":"V"},{"id":"h","name":"H","choice":"s"},{"id":"e","name":"E","choice":"s"}],
               "choices":[{"id":"s","name":"S"}]}""",
        )!!
        assertEquals(listOf("h", "e", "v"), catalog.ordered.map { it.id })
        assertEquals(listOf("h", "e"), catalog.labelsOf("s").map { it.id })
    }

    @Test
    fun `a label can be picked only in a choice of at least two labels`() {
        val catalog = parseFlowLabelCatalog(doc)!!
        assertTrue(catalog.canPick("ete"))
        assertFalse(catalog.canPick("vacances"))
        assertFalse(catalog.canPick("unknown"))
        val lonely = parseFlowLabelCatalog("""{"labels":[{"id":"a","name":"A","choice":"c"}],"choices":[{"id":"c","name":"C"}]}""")!!
        assertFalse(lonely.canPick("a"))
    }

    @Test
    fun `round-trips through its own encoding`() {
        val catalog = parseFlowLabelCatalog(doc)!!
        assertEquals(catalog, parseFlowLabelCatalog(catalog.encode()))
    }
}
