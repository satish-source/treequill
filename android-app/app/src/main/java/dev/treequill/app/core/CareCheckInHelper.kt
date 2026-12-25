package dev.treequill.app.core

import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.ReminderDto
import dev.treequill.app.data.SiteStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class CareUrgency {
    OVERDUE,
    DUE_TODAY,
    SUGGESTED_CHECKIN
}

data class CareTaskItem(
    val id: String,
    val title: String,
    val reason: String,
    val urgency: CareUrgency,
    val plantingRecord: PlantingRecord? = null,
    val reminder: ReminderDto? = null
)

object CareCheckInHelper {

    /**
     * Builds the actionable "What needs care today" list from overdue/due user reminders
     * plus young active plantings due for an initial or periodic survival check-in.
     */
    fun buildTodayCareTasks(
        plantings: List<PlantingRecord>,
        reminders: List<ReminderDto>,
        today: LocalDate = LocalDate.now(),
        limit: Int = 4
    ): List<CareTaskItem> {
        val plantingsById = plantings.associateBy { it.id }
        val coveredPlantingIds = mutableSetOf<String>()
        val items = mutableListOf<Pair<Int, CareTaskItem>>()

        reminders
            .filter { it.status == "pending" }
            .forEach { rem ->
                val dueDate = runCatching { LocalDate.parse(rem.scheduledFor.take(10)) }.getOrNull() ?: return@forEach
                val daysDiff = ChronoUnit.DAYS.between(dueDate, today)
                if (daysDiff < 0L) return@forEach

                val linked = rem.plantingId?.let { plantingsById[it] }
                linked?.id?.let { coveredPlantingIds.add(it) }

                val urgency = if (daysDiff > 0L) CareUrgency.OVERDUE else CareUrgency.DUE_TODAY
                val reason = when {
                    daysDiff == 1L -> "${rem.type.label} • 1 day overdue"
                    daysDiff > 1L -> "${rem.type.label} • $daysDiff days overdue"
                    else -> "${rem.type.label} • Due today"
                }
                val sortWeight = if (daysDiff > 0L) 0 else 1
                items.add(
                    sortWeight to CareTaskItem(
                        id = "rem_${rem.id}",
                        title = rem.title,
                        reason = reason,
                        urgency = urgency,
                        plantingRecord = linked,
                        reminder = rem
                    )
                )
            }

        plantings
            .asSequence()
            .filter { !it.isPendingSync && it.siteStatus == SiteStatus.ACTIVE && it.id !in coveredPlantingIds }
            .filter {
                it.condition == PlantCondition.SEED ||
                    it.condition == PlantCondition.SEEDLING ||
                    it.condition == PlantCondition.SAPLING
            }
            .forEach { rec ->
                val plantedDate = runCatching { LocalDate.parse(rec.plantingDate.take(10)) }.getOrNull() ?: return@forEach
                val ageDays = ChronoUnit.DAYS.between(plantedDate, today)
                if (ageDays >= 14L) {
                    val label = if (rec.plantingPhotos.isEmpty()) {
                        "Planted ${ageDays}d ago • Add proof photo & health check"
                    } else {
                        "Planted ${ageDays}d ago • Log survival check-in"
                    }
                    items.add(
                        2 to CareTaskItem(
                            id = "care_${rec.id}",
                            title = "${rec.displaySpeciesName} (${rec.treesCount} tree${if (rec.treesCount == 1) "" else "s"})",
                            reason = label,
                            urgency = CareUrgency.SUGGESTED_CHECKIN,
                            plantingRecord = rec
                        )
                    )
                }
            }

        return items
            .sortedBy { it.first }
            .map { it.second }
            .take(limit)
    }

    /**
     * Returns a short Duolingo-style milestone celebration copy when a planter hits meaningful
     * streaks or living-tree counts, or null when no headline milestone applies.
     */
    fun milestoneCelebration(verifiedTrees: Long, streakWeeks: Int): String? = when {
        verifiedTrees >= 100L -> "100+ Canopy Steward! Keep nurturing your grove."
        verifiedTrees >= 25L -> "25+ Living Grove unlocked — your canopy is taking shape."
        verifiedTrees >= 10L -> "10+ Verified Trees strong! Every check-in strengthens survival."
        streakWeeks >= 2 -> "$streakWeeks-week planting & care streak going strong!"
        verifiedTrees >= 1L -> "First living root verified! Check in at 14 days to track survival."
        else -> null
    }
}
