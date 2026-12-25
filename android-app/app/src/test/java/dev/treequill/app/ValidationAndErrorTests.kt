package dev.treequill.app

import dev.treequill.app.core.BackendApiException
import dev.treequill.app.core.BillingUrlHelper
import dev.treequill.app.core.OAuthRedirectParser
import dev.treequill.app.core.ParsedOAuthRedirect
import dev.treequill.app.core.ProToolkitHelpers
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.UserFacingException
import dev.treequill.app.core.Validation
import dev.treequill.app.core.WebsiteContentCatalog
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.SubscriptionDto
import dev.treequill.app.ui.components.MapPinProjector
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

        val auth401 = SafeErrors.toAuthMessage(BackendApiException("Invalid API key", statusCode = 401))
        assertTrue(auth401.contains("401"))
        assertFalse(auth401.contains("session expired"))

        val pkceErr = SafeErrors.toAuthMessage(BackendApiException("PKCE_VERIFIER_MISSING: expired"))
        assertTrue(pkceErr.contains("Continue with Google"))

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

    @Test
    fun parsesOAuthRedirectsAcrossCustomSchemeWebFallbackAndFragments() {
        val codeRes = OAuthRedirectParser.parse("dev.treequill.app://auth/callback?code=abc-123")
        assertEquals(ParsedOAuthRedirect.AuthorizationCode("abc-123"), codeRes)

        val fallbackRes = OAuthRedirectParser.parse("https://treequill.pages.dev/?code=web-code-9")
        assertEquals(ParsedOAuthRedirect.AuthorizationCode("web-code-9"), fallbackRes)

        val implicitRes = OAuthRedirectParser.parse(
            "dev.treequill.app://auth/callback#access_token=tok123&refresh_token=ref456&expires_in=3600"
        )
        assertEquals(
            ParsedOAuthRedirect.ImplicitTokens("tok123", "ref456", 3600L),
            implicitRes
        )

        val fragErr = OAuthRedirectParser.parse(
            "dev.treequill.app://auth/callback#error=access_denied&error_description=User+denied+access"
        )
        assertTrue(fragErr is ParsedOAuthRedirect.Error)
        assertTrue((fragErr as ParsedOAuthRedirect.Error).message.contains("User denied access"))

        assertEquals(
            ParsedOAuthRedirect.EmptyAuthCallback,
            OAuthRedirectParser.parse("dev.treequill.app://auth/callback")
        )
        assertEquals(
            ParsedOAuthRedirect.Ignored,
            OAuthRedirectParser.parse("https://treequill.pages.dev/trees/neem")
        )
    }

    @Test
    fun calculatesSpacingPlanMilestonesAndProExports() {
        val spacing = ProToolkitHelpers.calculateSpacingPlan(
            plotLengthMeters = 30.0,
            plotWidthMeters = 15.0,
            spacingMeters = 3.0
        )
        assertEquals(10, spacing.columns)
        assertEquals(5, spacing.rows)
        assertEquals(50, spacing.totalSaplings)
        assertEquals(250.0, spacing.estCo2LowKgPerYr, 0.01)

        val badges = ProToolkitHelpers.evaluateMilestones(verifiedTrees = 12, uniqueSpecies = 6)
        assertTrue(badges.first { it.code == "first_root" }.unlocked)
        assertTrue(badges.first { it.code == "ten_strong" }.unlocked)
        assertTrue(badges.first { it.code == "species_steward" }.unlocked)
        assertFalse(badges.first { it.code == "twenty_five_grove" }.unlocked)

        val sample = listOf(
            PlantingRecord(
                id = "rec-1",
                customSpeciesName = "Neem, Azadirachta",
                condition = PlantCondition.SAPLING,
                treesCount = 4,
                plantingDate = "2026-12-19",
                latitude = 12.9716,
                longitude = 77.5946,
                locationName = "School \"East\" Yard",
                notes = "Watered well"
            )
        )
        val csv = ProToolkitHelpers.buildPlantingsCsv(sample)
        assertTrue(csv.contains("\"Neem, Azadirachta\""))
        assertTrue(csv.contains("\"School \"\"East\"\" Yard\""))

        val geo = ProToolkitHelpers.buildPlantingsGeoJson(sample)
        assertTrue(geo.contains("\"FeatureCollection\""))
        assertTrue(geo.contains("77.5946"))
        assertTrue(geo.contains("12.9716"))

        assertEquals(PlanTier.PRO, BillingUrlHelper.resolvePlanTierFromPlayProduct(BillingUrlHelper.PLAY_PRO_YEARLY))
        assertEquals(PlanTier.TEAM, BillingUrlHelper.resolvePlanTierFromPlayProduct(BillingUrlHelper.PLAY_TEAM_MONTHLY))

        val stripeUrl = BillingUrlHelper.buildStripeCheckoutUrl("https://buy.stripe.com/test_1", "uid-9", "a@b.com")
        assertNotNull(stripeUrl)
        assertTrue(stripeUrl!!.contains("client_reference_id=uid-9"))

        val rzpUrl = BillingUrlHelper.buildRazorpayCheckoutUrl("https://rzp.io/l/team", "uid-9", "a@b.com", PlanTier.TEAM)
        assertNotNull(rzpUrl)
        assertTrue(rzpUrl!!.contains("notes%5Bplan%5D=team"))

        assertEquals(4, WebsiteContentCatalog.growthJourneyExamples.size)
        assertEquals(12, WebsiteContentCatalog.natureMoralThoughts.size)
        assertEquals(6, WebsiteContentCatalog.fieldPlantingGuides.size)

        val south = PlantingRecord(id = "s", latitude = 12.90, longitude = 77.50, plantingDate = "2026-12-19")
        val north = PlantingRecord(id = "n", latitude = 13.10, longitude = 77.70, plantingDate = "2026-12-19")
        val bounds = MapPinProjector.computeBounds(listOf(south, north))
        val (_, ySouth) = MapPinProjector.projectNormalized(south.latitude, south.longitude, bounds)
        val (_, yNorth) = MapPinProjector.projectNormalized(north.latitude, north.longitude, bounds)
        assertTrue("Northern latitude should project higher (smaller y)", yNorth < ySouth)
    }
}
