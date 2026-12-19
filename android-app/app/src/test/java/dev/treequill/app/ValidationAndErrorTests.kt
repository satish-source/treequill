package dev.treequill.app

import dev.treequill.app.core.BackendApiException
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.UserFacingException
import dev.treequill.app.core.Validation
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.SubscriptionDto
import dev.treequill.app.data.resolveEffectivePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class ValidationAndErrorTests {

    @Test
    fun enforcesPasswordAndPlantingValidationRules() {
        assertNotNull(Validation.validatePassword("weak"))
        assertNotNull(Validation.validatePassword("alllowercase12"))
        assertNotNull(Validation.validatePassword("NoDigitsAtAllHere"))
        assertNull(Validation.validatePassword("Treequill2026!"))

        assertNotNull(
            Validation.validatePlantingInput(
                speciesId = null,
                customSpeciesName = null,
                treesCountText = "1",
                plantingDate = "2026-12-19",
                latitudeText = "12.97",
                longitudeText = "77.59",
                locationName = null,
                notes = null
            )
        )

        assertNull(
            Validation.validatePlantingInput(
                speciesId = null,
                customSpeciesName = "Neem",
                treesCountText = "3",
                plantingDate = "2026-12-19",
                latitudeText = "12.97",
                longitudeText = "77.59",
                locationName = "School yard",
                notes = "Dark mulch"
            )
        )

        assertNotNull(Validation.validateProfileUpdate("Bad Name!", "Kavacha"))
        assertNull(Validation.validateProfileUpdate("kavacha_vyuha", "Kavacha"))
    }

    @Test
    fun mapsBackendErrorsSafelyWithoutLeakingInternals() {
        val rawSql = BackendApiException("syntax error near SELECT * FROM auth.users")
        val safeMsg = SafeErrors.toSafeMessage(rawSql)
        assertFalse(safeMsg.contains("auth.users"))

        val capMsg = SafeErrors.toSafeMessage(BackendApiException("PLAN_LIMIT_EXCEEDED: Free 25 tree limit reached"))
        assertTrue(capMsg.contains("Free 25 tree limit"))

        val pgrstMsg = SafeErrors.toSafeMessage(
            BackendApiException("Could not find the 'protection_type' column in the schema cache", code = "PGRST204")
        )
        assertTrue(pgrstMsg.contains("UPGRADE_DATABASE.sql"))
        assertFalse(pgrstMsg.contains("protection_type"))

        val netMsg = SafeErrors.toSafeMessage(UnknownHostException("zwszhsjlrqomclzpivzc.supabase.co"))
        assertTrue(netMsg.contains("Network unavailable"))

        val authHostErr = SafeErrors.toAuthMessage(UnknownHostException("example.supabase.co"))
        assertTrue(authHostErr.contains("DNS failed"))
        assertFalse(authHostErr.contains("Planting changes"))

        val clientMsg = SafeErrors.toSafeMessage(UserFacingException("Processed image still exceeds 5 MB upload limit."))
        assertEquals("Processed image still exceeds 5 MB upload limit.", clientMsg)
    }

    @Test
    fun resolvesEffectivePlanIncludingOneYearProLaunchPassAndExpiry() {
        val fixedNow = 1_797_700_000_000L // ~Dec 2026
        assertEquals(PlanTier.FREE, resolveEffectivePlan(null, fixedNow))

        val activePro = SubscriptionDto(
            plan = PlanTier.PRO,
            status = "trialing",
            currentPeriodEnd = "2027-12-19T00:00:00Z"
        )
        assertEquals(PlanTier.PRO, resolveEffectivePlan(activePro, fixedNow))

        val expiredPro = SubscriptionDto(
            plan = PlanTier.PRO,
            status = "trialing",
            currentPeriodEnd = "2026-12-01T00:00:00Z"
        )
        assertEquals(PlanTier.FREE, resolveEffectivePlan(expiredPro, fixedNow))
    }
}
