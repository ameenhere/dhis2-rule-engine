package org.hisp.dhis.rules.models

import kotlin.jvm.JvmOverloads

data class RuleEvent @JvmOverloads constructor(
    val event: String,
    val programStage: String,
    val programStageName: String,
    val status: RuleEventStatus,
    val eventDate: RuleLocalDate,
    val createdDate: RuleInstant,
    val createdAtClientDate: RuleInstant?,
    val dueDate: RuleLocalDate?,
    val completedDate: RuleLocalDate?,
    val organisationUnit: String,
    val organisationUnitCode: String?,
    val dataValues: List<RuleDataValue>,
    /**
     * The data values of the stored (saved) copy of this event, as read by `d2:storedValue` and
     * `d2:hasStoredValue` while this event is evaluated. Null when there is no stored copy, which
     * is the case on create and for callers that do not provide them: both read as "no stored
     * value". Stored values are not visible to the evaluation of other events.
     */
    val storedDataValues: List<RuleDataValue>? = null,
): Comparable<RuleEvent> {
    internal val resolvedCreatedDate get() = (createdAtClientDate ?: createdDate).instant

    override fun compareTo(other: RuleEvent): Int {
        val dateComparison = this.eventDate.compareTo(other.eventDate)
        if (dateComparison != 0) return dateComparison
        return this.resolvedCreatedDate.compareTo(other.resolvedCreatedDate)
    }
}
