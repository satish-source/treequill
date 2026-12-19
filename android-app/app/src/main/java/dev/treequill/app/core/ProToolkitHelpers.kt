package dev.treequill.app.core

import dev.treequill.app.data.PlantingRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SpacingPlanResult(
    val areaSqMeters: Double,
    val totalSaplings: Int,
    val rows: Int,
    val columns: Int,
    val estCo2LowKgPerYr: Double,
    val estCo2HighKgPerYr: Double
)

data class MilestoneBadgeStatus(
    val code: String,
    val title: String,
    val description: String,
    val currentValue: Long,
    val targetValue: Long,
    val unlocked: Boolean
) {
    val progressFraction: Float
        get() = if (targetValue <= 0L) 1f else (currentValue.toFloat() / targetValue.toFloat()).coerceIn(0f, 1f)
}

/**
 * Pure Kotlin field tools & export formatters verified in JVM unit tests.
 */
object ProToolkitHelpers {

    fun calculateSpacingPlan(
        plotLengthMeters: Double,
        plotWidthMeters: Double,
        spacingMeters: Double
    ): SpacingPlanResult {
        val len = plotLengthMeters.coerceIn(1.0, 10_000.0)
        val wid = plotWidthMeters.coerceIn(1.0, 10_000.0)
        val sp = spacingMeters.coerceIn(0.5, 50.0)

        val cols = max(1, floor(len / sp).toInt())
        val rows = max(1, floor(wid / sp).toInt())
        val total = rows * cols
        val area = len * wid
        return SpacingPlanResult(
            areaSqMeters = area,
            totalSaplings = total,
            rows = rows,
            columns = cols,
            estCo2LowKgPerYr = total * 5.0,
            estCo2HighKgPerYr = total * 15.0
        )
    }

    fun evaluateMilestones(verifiedTrees: Long, uniqueSpecies: Int): List<MilestoneBadgeStatus> = listOf(
        MilestoneBadgeStatus(
            code = "first_root",
            title = "First Root",
            description = "Log & verify 1 planted tree",
            currentValue = verifiedTrees,
            targetValue = 1,
            unlocked = verifiedTrees >= 1
        ),
        MilestoneBadgeStatus(
            code = "ten_strong",
            title = "Ten Strong",
            description = "Verify 10 living trees",
            currentValue = verifiedTrees,
            targetValue = 10,
            unlocked = verifiedTrees >= 10
        ),
        MilestoneBadgeStatus(
            code = "species_steward",
            title = "Species Steward",
            description = "Plant 5 distinct species",
            currentValue = uniqueSpecies.toLong(),
            targetValue = 5,
            unlocked = uniqueSpecies >= 5
        ),
        MilestoneBadgeStatus(
            code = "twenty_five_grove",
            title = "25 Grove",
            description = "Grow a verified grove of 25 trees",
            currentValue = verifiedTrees,
            targetValue = 25,
            unlocked = verifiedTrees >= 25
        ),
        MilestoneBadgeStatus(
            code = "hundred_canopy",
            title = "Hundred Canopy",
            description = "Reach 100 verified trees",
            currentValue = verifiedTrees,
            targetValue = 100,
            unlocked = verifiedTrees >= 100
        )
    )

    fun buildPlantingsCsv(plantings: List<PlantingRecord>): String {
        val header = listOf(
            "id",
            "species",
            "scientific_name",
            "trees_count",
            "accepted_trees_count",
            "stage",
            "purpose",
            "protection",
            "site_status",
            "planting_date",
            "latitude",
            "longitude",
            "location_name",
            "photo_count",
            "public",
            "notes"
        ).joinToString(",")

        val rows = plantings.map { p ->
            listOf(
                p.id,
                p.displaySpeciesName,
                p.species?.scientificName.orEmpty(),
                p.treesCount.toString(),
                p.acceptedTreesCount.toString(),
                p.condition.label,
                p.purpose.label,
                p.protectionType.label,
                p.siteStatus.label,
                p.plantingDate,
                String.format(Locale.US, "%.5f", p.latitude),
                String.format(Locale.US, "%.5f", p.longitude),
                p.locationName.orEmpty(),
                p.plantingPhotos.size.toString(),
                p.isPublic.toString(),
                p.notes.orEmpty()
            ).joinToString(",") { csvCell(it) }
        }
        return (listOf(header) + rows).joinToString("\n")
    }

    fun buildPlantingsGeoJson(plantings: List<PlantingRecord>): String {
        val collection = buildJsonObject {
            put("type", "FeatureCollection")
            put(
                "features",
                buildJsonArray {
                    plantings.forEach { p ->
                        add(
                            buildJsonObject {
                                put("type", "Feature")
                                put(
                                    "geometry",
                                    buildJsonObject {
                                        put("type", "Point")
                                        put(
                                            "coordinates",
                                            buildJsonArray {
                                                add(kotlinx.serialization.json.JsonPrimitive(p.longitude))
                                                add(kotlinx.serialization.json.JsonPrimitive(p.latitude))
                                            }
                                        )
                                    }
                                )
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("id", p.id)
                                        put("species", p.displaySpeciesName)
                                        put("trees_count", p.treesCount)
                                        put("accepted_trees_count", p.acceptedTreesCount)
                                        put("condition", p.condition.wireValue)
                                        put("protection", p.protectionType.wireValue)
                                        put("site_status", p.siteStatus.wireValue)
                                        put("planting_date", p.plantingDate)
                                        put("location_name", p.locationName.orEmpty())
                                        put("photo_verified", p.plantingPhotos.isNotEmpty())
                                    }
                                )
                            }
                        )
                    }
                }
            )
        }
        return Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), collection)
    }

    fun squareDimensionsFromAreaHectares(hectares: Double): Pair<Double, Double> {
        val sqMeters = (hectares.coerceIn(0.01, 10_000.0)) * 10_000.0
        val side = (sqrt(sqMeters) * 10.0).roundToInt() / 10.0
        return side to side
    }

    private fun csvCell(raw: String): String {
        val safe = raw.replace("\r", " ").replace("\n", " ")
        val needsQuotes = safe.contains(',') || safe.contains('"') || safe.contains(';')
        return if (needsQuotes) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }
}
