package dev.treequill.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PlanTier(val label: String) {
    @SerialName("free") FREE("FREE"),
    @SerialName("pro") PRO("PRO"),
    @SerialName("team") TEAM("TEAM")
}

@Serializable
enum class PlantCondition(val wireValue: String, val label: String) {
    @SerialName("seed") SEED("seed", "Seed"),
    @SerialName("seedling") SEEDLING("seedling", "Seedling"),
    @SerialName("sapling") SAPLING("sapling", "Sapling"),
    @SerialName("young_tree") YOUNG_TREE("young_tree", "Young Tree"),
    @SerialName("mature_tree") MATURE_TREE("mature_tree", "Mature Tree"),
    @SerialName("old_growth") OLD_GROWTH("old_growth", "Old Growth")
}

@Serializable
enum class PlantUse(val wireValue: String, val label: String) {
    @SerialName("shade_cooling") SHADE_COOLING("shade_cooling", "Shade & Cooling"),
    @SerialName("fruit_production") FRUIT_PRODUCTION("fruit_production", "Fruit & Food"),
    @SerialName("wood_timber") WOOD_TIMBER("wood_timber", "Timber & Agroforestry"),
    @SerialName("medicinal") MEDICINAL("medicinal", "Medicinal"),
    @SerialName("ornamental") ORNAMENTAL("ornamental", "Ornamental"),
    @SerialName("soil_conservation") SOIL_CONSERVATION("soil_conservation", "Soil & Erosion Control"),
    @SerialName("wildlife_habitat") WILDLIFE_HABITAT("wildlife_habitat", "Wildlife Habitat"),
    @SerialName("estimated_carbon") ESTIMATED_CARBON("estimated_carbon", "Estimated Carbon Capture"),
    @SerialName("other") OTHER("other", "Other")
}

@Serializable
enum class ProtectionType(val wireValue: String, val label: String) {
    @SerialName("none") NONE("none", "None (Exposed)"),
    @SerialName("wire_cage") WIRE_CAGE("wire_cage", "Wire Mesh Cage"),
    @SerialName("bamboo_guard") BAMBOO_GUARD("bamboo_guard", "Bamboo Guard"),
    @SerialName("wooden_stake") WOODEN_STAKE("wooden_stake", "Marker Stake"),
    @SerialName("tree_shelter") TREE_SHELTER("tree_shelter", "Tree Shelter Tube"),
    @SerialName("fenced_plot") FENCED_PLOT("fenced_plot", "Fenced Plot / Compound"),
    @SerialName("thorny_brush") THORNY_BRUSH("thorny_brush", "Thorny Brush Barrier"),
    @SerialName("other") OTHER("other", "Other Guard")
}

@Serializable
enum class SiteStatus(val wireValue: String, val label: String) {
    @SerialName("active") ACTIVE("active", "Active"),
    @SerialName("lost_archived") LOST_ARCHIVED("lost_archived", "Archived loss"),
    @SerialName("replanted") REPLANTED("replanted", "Replanted")
}

@Serializable
enum class CheckInStatus(val wireValue: String, val label: String) {
    @SerialName("thriving") THRIVING("thriving", "Thriving"),
    @SerialName("healthy") HEALTHY("healthy", "Healthy"),
    @SerialName("stressed") STRESSED("stressed", "Stressed"),
    @SerialName("damaged") DAMAGED("damaged", "Damaged"),
    @SerialName("dead") DEAD("dead", "Did not survive / Destroyed")
}

@Serializable
enum class LossCause(val wireValue: String, val label: String) {
    @SerialName("animal_grazing") ANIMAL_GRAZING("animal_grazing", "Animal grazing / wildlife"),
    @SerialName("mowed_cleared") MOWED_CLEARED("mowed_cleared", "Accidentally mowed / cleared"),
    @SerialName("vandalism") VANDALISM("vandalism", "Vandalism / intentional damage"),
    @SerialName("construction") CONSTRUCTION("construction", "Construction / digging"),
    @SerialName("uprooted_stolen") UPROOTED_STOLEN("uprooted_stolen", "Uprooted or stolen"),
    @SerialName("drought_heat") DROUGHT_HEAT("drought_heat", "Drought / heat stress"),
    @SerialName("flood_storm") FLOOD_STORM("flood_storm", "Flood / storm"),
    @SerialName("pest_disease") PEST_DISEASE("pest_disease", "Pests or disease"),
    @SerialName("other") OTHER("other", "Other / unknown")
}

@Serializable
enum class ReminderType(val wireValue: String, val label: String) {
    @SerialName("watering") WATERING("watering", "Watering"),
    @SerialName("checkin") CHECKIN("checkin", "Growth Check-in"),
    @SerialName("pruning") PRUNING("pruning", "Pruning & Care"),
    @SerialName("custom") CUSTOM("custom", "Custom")
}

@Serializable
data class ProfileDto(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    val role: String = "user",
    val bio: String? = null,
    val location: String? = null,
    @SerialName("is_profile_public") val isProfilePublic: Boolean = false,
    @SerialName("streak_weeks") val streakWeeks: Int = 0,
    @SerialName("last_planted_at") val lastPlantedAt: String? = null,
    @SerialName("is_banned") val isBanned: Boolean = false,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class SubscriptionDto(
    val id: String = "",
    @SerialName("user_id") val userId: String? = null,
    @SerialName("organization_id") val organizationId: String? = null,
    val provider: String = "stripe",
    val plan: PlanTier = PlanTier.FREE,
    val status: String = "active",
    @SerialName("trial_ends_at") val trialEndsAt: String? = null,
    @SerialName("current_period_end") val currentPeriodEnd: String? = null,
    @SerialName("cancel_at_period_end") val cancelAtPeriodEnd: Boolean = false
)

@Serializable
data class SpeciesDto(
    val id: String,
    val slug: String = "",
    @SerialName("common_name") val commonName: String,
    @SerialName("scientific_name") val scientificName: String? = null,
    val region: String = "",
    @SerialName("climate_zones") val climateZones: List<String> = emptyList(),
    @SerialName("avg_co2_kg_low") val avgCo2KgLow: Double = 5.0,
    @SerialName("avg_co2_kg_high") val avgCo2KgHigh: Double = 15.0,
    @SerialName("is_custom") val isCustom: Boolean = false,
    @SerialName("created_by") val createdBy: String? = null
)

@Serializable
data class PlantingPhotoDto(
    val id: String = "",
    @SerialName("planting_id") val plantingId: String,
    @SerialName("checkin_id") val checkinId: String? = null,
    @SerialName("user_id") val userId: String = "",
    @SerialName("storage_path") val storagePath: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("size_bytes") val sizeBytes: Int = 0,
    val caption: String? = null,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class PlantingRecord(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("organization_id") val organizationId: String? = null,
    @SerialName("species_id") val speciesId: String? = null,
    @SerialName("custom_species_name") val customSpeciesName: String? = null,
    val condition: PlantCondition = PlantCondition.SAPLING,
    val purpose: PlantUse = PlantUse.SHADE_COOLING,
    @SerialName("trees_count") val treesCount: Int = 1,
    @SerialName("planting_date") val plantingDate: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    @SerialName("location_name") val locationName: String? = null,
    val notes: String? = null,
    @SerialName("is_public") val isPublic: Boolean = false,
    @SerialName("protection_type") val protectionType: ProtectionType = ProtectionType.NONE,
    @SerialName("site_status") val siteStatus: SiteStatus = SiteStatus.ACTIVE,
    @SerialName("replanted_from_id") val replantedFromId: String? = null,
    @SerialName("client_mutation_id") val clientMutationId: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    val species: SpeciesDto? = null,
    @SerialName("planting_photos") val plantingPhotos: List<PlantingPhotoDto> = emptyList(),
    // Local-only offline queue fields (ignored by Supabase payloads)
    val isPendingSync: Boolean = false,
    val localPhotoPath: String? = null,
    val syncError: String? = null
) {
    val displaySpeciesName: String
        get() = species?.commonName ?: customSpeciesName ?: "Tree"

    val hasPhotoProof: Boolean
        get() = plantingPhotos.isNotEmpty() || !localPhotoPath.isNullOrBlank()

    val acceptedTreesCount: Int
        get() = if (siteStatus == SiteStatus.ACTIVE && plantingPhotos.isNotEmpty()) treesCount else 0
}

@Serializable
data class GrowthCheckInDto(
    val id: String,
    @SerialName("planting_id") val plantingId: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("checked_at") val checkedAt: String,
    val status: CheckInStatus,
    @SerialName("growth_stage") val growthStage: PlantCondition? = null,
    @SerialName("survived_count") val survivedCount: Int = 0,
    @SerialName("height_cm") val heightCm: Double? = null,
    @SerialName("loss_cause") val lossCause: LossCause? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class ReminderDto(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("planting_id") val plantingId: String? = null,
    val type: ReminderType = ReminderType.WATERING,
    val title: String,
    val notes: String? = null,
    @SerialName("scheduled_for") val scheduledFor: String,
    @SerialName("recurrence_days") val recurrenceDays: Int? = null,
    val status: String = "pending",
    @SerialName("sent_at") val sentAt: String? = null,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class CertificateDto(
    val id: String,
    val code: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("organization_id") val organizationId: String? = null,
    @SerialName("recipient_name") val recipientName: String,
    @SerialName("tree_count_snapshot") val treeCountSnapshot: Int = 0,
    @SerialName("species_count_snapshot") val speciesCountSnapshot: Int = 0,
    @SerialName("issued_at") val issuedAt: String = ""
)

@Serializable
data class AnalyticsNamedCount(
    val name: String = "",
    val trees: Int = 0
)

@Serializable
data class AnalyticsProtectionStat(
    val protection: String = "",
    val trees: Int = 0,
    val checkedTrees: Int = 0,
    val survivedTrees: Int = 0,
    val survivalRate: Double? = null
)

@Serializable
data class AnalyticsLossStat(
    val cause: String = "",
    val incidents: Int = 0,
    val treesAffected: Int = 0
)

@Serializable
data class AnalyticsMonthStat(
    val month: String = "",
    val trees: Int = 0
)

@Serializable
data class UserAnalyticsDto(
    val totalTrees: Long = 0L,
    val totalRecords: Int = 0,
    val unverifiedTrees: Long = 0L,
    val unverifiedRecords: Int = 0,
    val totalLostTrees: Long = 0L,
    val replantedSpots: Int = 0,
    val uniqueSpecies: Int = 0,
    val estimatedAnnualCo2KgLow: Double = 0.0,
    val estimatedAnnualCo2KgHigh: Double = 0.0,
    val checkedSurvivalRate: Double? = null,
    val bySpecies: List<AnalyticsNamedCount> = emptyList(),
    val byPurpose: List<AnalyticsNamedCount> = emptyList(),
    val byCondition: List<AnalyticsNamedCount> = emptyList(),
    val byProtection: List<AnalyticsProtectionStat> = emptyList(),
    val byLossCause: List<AnalyticsLossStat> = emptyList(),
    val monthlyTimeline: List<AnalyticsMonthStat> = emptyList()
)

@Serializable
data class PlantingDraftPayload(
    val speciesId: String? = null,
    val customSpeciesName: String? = null,
    val speciesDisplayName: String = "",
    val condition: PlantCondition = PlantCondition.SAPLING,
    val purpose: PlantUse = PlantUse.SHADE_COOLING,
    val protectionType: ProtectionType = ProtectionType.NONE,
    val treesCount: Int = 1,
    val plantingDate: String,
    val latitude: Double,
    val longitude: Double,
    val locationName: String? = null,
    val notes: String? = null,
    val isPublic: Boolean = false,
    val replantedFromId: String? = null,
    val archivePreviousSpot: Boolean = true,
    val scheduleReminderDays: Int? = null
)

@Serializable
data class SavedPlantingFormDraft(
    val speciesId: String = "",
    val useCustomSpecies: Boolean = false,
    val customSpeciesName: String = "",
    val treesCountText: String = "1",
    val plantingDate: String = "",
    val latitudeText: String = "",
    val longitudeText: String = "",
    val locationName: String = "",
    val notes: String = "",
    val condition: PlantCondition = PlantCondition.SAPLING,
    val purpose: PlantUse = PlantUse.SHADE_COOLING,
    val protection: ProtectionType = ProtectionType.NONE,
    val isPublic: Boolean = false,
    val scheduleReminder: Boolean = true,
    val reminderDays: Int = 30,
    val localPhotoPath: String? = null,
    val localPhotoSizeBytes: Int = 0
)

@Serializable
data class CheckInDraftPayload(
    val checkedAt: String,
    val status: CheckInStatus,
    val growthStage: PlantCondition,
    val survivedCount: Int,
    val heightCm: Double? = null,
    val lossCause: LossCause? = null,
    val notes: String? = null,
    val archiveLostSpot: Boolean = false
)

@Serializable
data class LeaderboardEntryDto(
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    val location: String? = null,
    @SerialName("total_trees") val totalTrees: Long = 0L,
    @SerialName("unique_species") val uniqueSpecies: Long = 0L,
    @SerialName("streak_weeks") val streakWeeks: Int = 0
)

@Serializable
data class CommunityFeedEventDto(
    @SerialName("event_id") val eventId: String = "",
    @SerialName("event_type") val eventType: String = "planted",
    @SerialName("planting_id") val plantingId: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("species_name") val speciesName: String = "",
    @SerialName("trees_count") val treesCount: Int = 0,
    @SerialName("has_photo_proof") val hasPhotoProof: Boolean? = null,
    @SerialName("planting_date") val plantingDate: String = "",
    @SerialName("current_stage") val currentStage: String = "",
    @SerialName("stage_at_event") val stageAtEvent: String = "",
    val status: String? = null,
    @SerialName("survived_count") val survivedCount: Int = 0,
    @SerialName("height_cm") val heightCm: Double? = null,
    @SerialName("loss_cause") val lossCause: String? = null,
    @SerialName("protection_type") val protectionType: String = "none",
    @SerialName("site_status") val siteStatus: String = "active",
    @SerialName("location_name") val locationName: String? = null,
    val notes: String? = null,
    @SerialName("event_date") val eventDate: String = ""
)

@Serializable
data class PublicTimelineEntryDto(
    val id: String = "",
    val checkedAt: String = "",
    val status: String = "",
    val growthStage: String? = null,
    val survivedCount: Int = 0,
    val heightCm: Double? = null,
    val lossCause: String? = null,
    val notes: String? = null
)

@Serializable
data class VerifiedCertificateDto(
    val code: String = "",
    val recipientName: String = "",
    val treeCount: Int = 0,
    val speciesCount: Int = 0,
    val issuedAt: String = "",
    val organizationName: String? = null
)

@Serializable
data class VerifiedTreeDto(
    val id: String = "",
    val speciesName: String = "",
    val scientificName: String? = null,
    val treesCount: Int = 0,
    val acceptedTrees: Int? = null,
    val hasPhotoProof: Boolean? = null,
    val condition: String = "",
    val protectionType: String = "none",
    val siteStatus: String = "active",
    val plantingDate: String = "",
    val locationName: String? = null,
    val planterName: String? = null,
    val planterHandle: String? = null,
    val timeline: List<PublicTimelineEntryDto> = emptyList()
)

@Serializable
data class SponsorPartnerRefDto(
    val name: String = "",
    val status: String = ""
)

@Serializable
data class SponsorProjectDto(
    val id: String = "",
    val title: String = "",
    val slug: String = "",
    val country: String = "",
    val region: String = "",
    @SerialName("price_per_tree_cents") val pricePerTreeCents: Int = 500,
    val currency: String = "USD",
    @SerialName("payment_link_url") val paymentLinkUrl: String? = null,
    @SerialName("target_trees") val targetTrees: Int = 0,
    @SerialName("funded_trees") val fundedTrees: Int = 0,
    @SerialName("planted_trees") val plantedTrees: Int = 0,
    @SerialName("species_summary") val speciesSummary: String = "",
    @SerialName("partner_organizations") val partner: SponsorPartnerRefDto? = null
)

data class OrganizationSummaryDto(
    val id: String,
    val name: String,
    val slug: String,
    val description: String?,
    val brandColor: String,
    val seatLimit: Int,
    val myRole: String
)

@Serializable
data class OrgMemberProfileRefDto(
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null
)

@Serializable
data class OrgMemberDto(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    val role: String = "member",
    val profiles: OrgMemberProfileRefDto? = null
)

@Serializable
data class OrgChallengeDto(
    val id: String = "",
    val title: String = "",
    @SerialName("target_trees") val targetTrees: Int = 100,
    @SerialName("starts_at") val startsAt: String = "",
    @SerialName("ends_at") val endsAt: String = ""
)

@Serializable
data class OrgAnalyticsDto(
    val totalTrees: Long = 0L,
    val totalRecords: Int = 0,
    val unverifiedTrees: Long = 0L,
    val unverifiedRecords: Int = 0,
    val uniqueSpecies: Int = 0,
    val memberCount: Int = 0,
    val estimatedAnnualCo2KgLow: Double = 0.0,
    val estimatedAnnualCo2KgHigh: Double = 0.0,
    val bySpecies: List<AnalyticsNamedCount> = emptyList()
)

@Serializable
data class AdminOverviewDto(
    val totalUsers: Int = 0,
    val proSubscriptions: Int = 0,
    val teamSubscriptions: Int = 0,
    val totalTrees: Long = 0L,
    val openReports: Int = 0,
    val pendingPartners: Int = 0
)

@Serializable
data class ContentReportDto(
    val id: String = "",
    @SerialName("target_type") val targetType: String = "",
    @SerialName("target_id") val targetId: String = "",
    val reason: String = "",
    val status: String = "open",
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class PartnerOrgDto(
    val id: String = "",
    val name: String = "",
    val country: String = "",
    val status: String = "pending",
    val website: String? = null
)

fun resolveEffectivePlan(sub: SubscriptionDto?, nowMs: Long = System.currentTimeMillis()): PlanTier {
    if (sub == null) return PlanTier.FREE
    if (sub.status != "active" && sub.status != "trialing") return PlanTier.FREE
    val endIso = sub.currentPeriodEnd
    if (!endIso.isNullOrBlank()) {
        val endMs = try {
            java.time.Instant.parse(endIso).toEpochMilli()
        } catch (_: Exception) {
            return PlanTier.FREE
        }
        if (endMs <= nowMs) return PlanTier.FREE
    }
    return sub.plan
}
