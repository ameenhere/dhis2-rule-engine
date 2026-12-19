package org.hisp.dhis.rules

import org.hisp.dhis.rules.api.RuleEngine
import org.hisp.dhis.rules.api.RuleEngineContext
import org.hisp.dhis.rules.models.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Tests `d2:storedValue` and `d2:hasStoredValue`, which read the stored copy of the evaluated event
 * ([RuleEvent.storedDataValues]).
 */
class StoredValueTest {
    private val variables =
        listOf(
            RuleVariableCurrentEvent("fow", true, listOf(), "de_fow", RuleValueType.TEXT),
            RuleVariableCurrentEvent("loc", true, listOf(), "de_loc", RuleValueType.TEXT),
            RuleVariableCurrentEvent("status", false, listOf(Option("Closed", "CLOSED")), "de_status", RuleValueType.TEXT),
            RuleVariableNewestStageEvent("adm_fow", true, listOf(), "de_fow", RuleValueType.TEXT, "admin"),
            RuleVariableAttribute("attr", true, listOf(), "tea", RuleValueType.TEXT),
        )

    private val enrollment =
        RuleEnrollment(
            enrollment = "enrollment",
            programName = "program",
            incidentDate = RuleLocalDate.currentDate(),
            enrollmentDate = RuleLocalDate.currentDate(),
            status = RuleEnrollmentStatus.ACTIVE,
            organisationUnit = "ou",
            organisationUnitCode = "ou_code",
            attributeValues = listOf(RuleAttributeValue("tea", "x")),
        )

    private fun event(
        uid: String,
        dataValues: List<RuleDataValue>,
        storedDataValues: List<RuleDataValue>?,
        stage: String = "admin",
    ) = RuleEvent(
        event = uid,
        programStage = stage,
        programStageName = stage,
        status = RuleEventStatus.ACTIVE,
        eventDate = RuleLocalDate.currentDate(),
        createdDate = RuleInstant.now(),
        createdAtClientDate = null,
        dueDate = null,
        completedDate = null,
        organisationUnit = "ou",
        organisationUnitCode = null,
        dataValues = dataValues,
        storedDataValues = storedDataValues,
    )

    private val handover =
        event(
            "admin_event",
            listOf(RuleDataValue("de_fow", "FOW-2"), RuleDataValue("de_loc", "LOC-2"), RuleDataValue("de_status", "CLOSED")),
            listOf(RuleDataValue("de_fow", "FOW-1"), RuleDataValue("de_loc", "LOC-1")),
        )

    private val create =
        event("new_event", listOf(RuleDataValue("de_fow", "FOW-2"), RuleDataValue("de_loc", "LOC-2")), null)

    private fun display(condition: String) =
        Rule(condition, listOf(RuleAction("'result'", "DISPLAYTEXT", mapOf("location" to "feedback"))), "rule", "rule")

    private fun assign(expression: String) =
        Rule("true", listOf(RuleAction(expression, RuleAction.ASSIGN, mapOf("field" to "target"))), "rule", "rule")

    private fun context(vararg rules: Rule) =
        RuleEngineContext(rules.toList(), variables, environment = TriggerEnvironment.SERVER, includeErrorEffects = true)

    private fun evaluate(event: RuleEvent, rule: Rule): List<RuleEffect> =
        RuleEngine.getInstance().evaluate(event, enrollment, listOf(), context(rule))

    private fun assignedValue(event: RuleEvent, expression: String): String? =
        evaluate(event, assign(expression)).single().data

    private fun fires(event: RuleEvent, condition: String): Boolean =
        evaluate(event, display(condition)).isNotEmpty()

    @Test
    fun storedValueReadsTheStoredCopyOfTheEvaluatedEvent() {
        assertEquals("FOW-1", assignedValue(handover, "d2:storedValue('fow')"))
        assertEquals("FOW-1", assignedValue(handover, "d2:storedValue(#{fow})"))
        assertEquals("FOW-2", assignedValue(handover, "#{fow}"))
    }

    @Test
    fun storedValueIsResolvedForEveryDataElementBackedVariable() {
        // adm_fow reads the newest admin event, but its stored value is that of the evaluated event
        assertEquals("FOW-1", assignedValue(handover, "d2:storedValue('adm_fow')"))
    }

    @Test
    fun storedValueDetectsAChangedPair() {
        val changed = "d2:hasStoredValue('fow') && (d2:storedValue('fow') != #{fow} || d2:storedValue('loc') != #{loc})"
        assertTrue(fires(handover, changed))
        assertTrue(!fires(create, changed))
        val unchanged =
            event(
                "admin_event",
                listOf(RuleDataValue("de_fow", "FOW-1"), RuleDataValue("de_loc", "LOC-1")),
                listOf(RuleDataValue("de_fow", "FOW-1"), RuleDataValue("de_loc", "LOC-1")),
            )
        assertTrue(!fires(unchanged, changed))
    }

    @Test
    fun noStoredCopyMeansCreate() {
        assertTrue(fires(create, "!d2:hasStoredValue('fow')"))
        assertEquals(null, assignedValue(create, "d2:storedValue('fow')"))
    }

    @Test
    fun storedCopyWithoutTheValue() {
        assertTrue(fires(handover, "!d2:hasStoredValue('status')"))
        assertTrue(fires(handover, "d2:hasValue('status')"))
    }

    @Test
    fun storedValueUsesOptionNamesLikeTheCurrentValue() {
        val closed =
            event("e", listOf(RuleDataValue("de_status", "CLOSED")), listOf(RuleDataValue("de_status", "CLOSED")))
        assertEquals("Closed", assignedValue(closed, "d2:storedValue('status')"))
        assertTrue(fires(closed, "d2:storedValue('status') == #{status}"))
    }

    @Test
    fun storedValueOfAttributeVariableIsAnError() {
        val effect = evaluate(handover, display("d2:hasStoredValue('attr')")).single()
        assertEquals(RuleAction.ERROR, effect.ruleAction.type)
        assertNotNull(effect.error)
    }

    @Test
    fun storedValueOfUnknownVariableIsAnError() {
        val effect = evaluate(handover, display("d2:hasStoredValue('nope')")).single()
        assertEquals(RuleAction.ERROR, effect.ruleAction.type)
    }

    @Test
    fun enrollmentPassHasNoStoredValues() {
        val effects =
            RuleEngine.getInstance().evaluate(enrollment, listOf(handover), context(display("!d2:hasStoredValue('fow')")))
        assertEquals(1, effects.size)
    }

    @Test
    fun evaluateAllGivesEachEventOnlyItsOwnStoredCopy() {
        val comment =
            event(
                "comment",
                listOf(RuleDataValue("de_fow", "FOW-9"), RuleDataValue("de_loc", "LOC-9")),
                null,
                stage = "comment",
            )
        val rule = assign("d2:concatenate(d2:storedValue('fow'), '/', #{fow})")
        val results =
            RuleEngine.getInstance().evaluateAll(enrollment, listOf(handover, comment), context(rule))
                .associateBy { it.trackerObjectUid }
        assertEquals("FOW-1/FOW-2", results.getValue("admin_event").ruleEffects.single().data)
        assertEquals("/FOW-9", results.getValue("comment").ruleEffects.single().data)
    }
}
