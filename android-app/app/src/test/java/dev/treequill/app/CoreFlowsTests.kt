package dev.treequill.app

import dev.treequill.app.core.AuthSessionStorage
import dev.treequill.app.core.BackendApiException
import dev.treequill.app.core.CareCheckInHelper
import dev.treequill.app.core.CareUrgency
import dev.treequill.app.core.CrashReporter
import dev.treequill.app.core.StoredAuthSession
import dev.treequill.app.core.SupabaseRuntimeConfig
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingDraftPayload
import dev.treequill.app.data.PlantingPhotoDto
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.ReminderDto
import dev.treequill.app.data.ReminderType
import dev.treequill.app.data.SupabaseClient
import kotlinx.coroutines.test.runTest
import okhttp3.Dns
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class CoreFlowsTests {

    private class InMemorySessionStorage(
        initialSession: StoredAuthSession? = null,
        initialVerifier: String? = null
    ) : AuthSessionStorage {
        var current: StoredAuthSession? = initialSession
        private var verifierValue: String? = initialVerifier

        override fun getSession(): StoredAuthSession? = current
        override fun saveSession(session: StoredAuthSession) {
            current = session
        }
        override fun clearSession() {
            current = null
            verifierValue = null
        }
        override fun savePkceVerifier(verifier: String) {
            verifierValue = verifier
        }
        override fun getPkceVerifier(): String? = verifierValue
        override fun clearPkceVerifier() {
            verifierValue = null
        }
        override fun consumePkceVerifier(): String? {
            val v = verifierValue
            verifierValue = null
            return v
        }
    }

    private lateinit var server: MockWebServer

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    private fun createClient(storage: AuthSessionStorage): SupabaseClient {
        val baseUrl = server.url("/").toString().trimEnd('/')
        return SupabaseClient(
            context = null,
            sessionStore = storage,
            configProvider = {
                SupabaseRuntimeConfig(
                    url = baseUrl,
                    anonKey = "anon-key-test",
                    siteUrl = "https://treequill.pages.dev"
                )
            },
            customDns = Dns.SYSTEM
        )
    }

    @Test
    fun loginAndPkceExchangePersistSessionAndAutoRefreshExpiredJwt() = runTest {
        val storage = InMemorySessionStorage(initialVerifier = "test-pkce-verifier")
        val client = createClient(storage)

        // 1. Password sign-in stores encrypted session fields cleanly
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "jwt-1",
                  "refresh_token": "ref-1",
                  "expires_in": 3600,
                  "user": { "id": "uid-100", "email": "steward@treequill.app" }
                }
                """.trimIndent()
            )
        )
        val loggedIn = client.signInWithPassword("steward@treequill.app", "SecretPass123")
        assertEquals("uid-100", loggedIn.userId)
        assertEquals("jwt-1", storage.current?.accessToken)

        // 2. PKCE exchange uses stored verifier & clears it after exchange
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "jwt-oauth",
                  "refresh_token": "ref-oauth",
                  "expires_in": 3600,
                  "user": { "id": "uid-oauth", "email": "google@treequill.app" }
                }
                """.trimIndent()
            )
        )
        val oauthSess = client.exchangeOAuthCode("auth-code-999")
        assertEquals("uid-oauth", oauthSess.userId)
        assertNull(storage.getPkceVerifier())

        // 3. Expired token returns 401 -> client refreshes automatically & retries original request
        val futureEpoch = (System.currentTimeMillis() / 1000L) + 300L
        storage.saveSession(
            StoredAuthSession(
                accessToken = "stale-jwt",
                refreshToken = "valid-refresh",
                expiresAtEpochSec = futureEpoch,
                userId = "uid-oauth",
                email = "google@treequill.app"
            )
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"JWT expired"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "fresh-jwt-2",
                  "refresh_token": "fresh-ref-2",
                  "expires_in": 3600,
                  "user": { "id": "uid-oauth", "email": "google@treequill.app" }
                }
                """.trimIndent()
            )
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

        val plantings = client.fetchPlantings("uid-oauth")
        assertTrue(plantings.isEmpty())
        assertEquals("fresh-jwt-2", storage.current?.accessToken)
        assertEquals("fresh-ref-2", storage.current?.refreshToken)
    }

    @Test
    fun revokedRefreshTokenClearsSessionSafely() = runTest {
        val storage = InMemorySessionStorage(
            initialSession = StoredAuthSession(
                accessToken = "expired",
                refreshToken = "revoked-ref",
                expiresAtEpochSec = 100L, // already expired
                userId = "uid-1",
                email = "a@b.com"
            )
        )
        val client = createClient(storage)
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))

        var threw = false
        try {
            client.ensureValidSession()
        } catch (ex: BackendApiException) {
            threw = true
            assertEquals(400, ex.statusCode)
        }
        assertTrue(threw)
        assertNull(storage.current)
    }

    @Test
    fun upsertPlantingIdempotentResolvesExistingRowOnDuplicateConflict() = runTest {
        val futureEpoch = (System.currentTimeMillis() / 1000L) + 3600L
        val storage = InMemorySessionStorage(
            initialSession = StoredAuthSession(
                accessToken = "jwt-ok",
                refreshToken = "ref-ok",
                expiresAtEpochSec = futureEpoch,
                userId = "uid-55",
                email = "planter@treequill.app"
            )
        )
        val client = createClient(storage)

        // PostgREST resolution=ignore-duplicates returns [] when client_mutation_id already exists
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        // Client falls back cleanly to GET by client_mutation_id
        server.enqueue(MockResponse().setResponseCode(200).setBody("""[{"id":"planting-existing-77"}]"""))

        val resolvedId = client.upsertPlantingIdempotent(
            draft = PlantingDraftPayload(
                customSpeciesName = "Banyan",
                speciesDisplayName = "Banyan",
                treesCount = 2,
                plantingDate = "2026-12-25",
                latitude = 12.9716,
                longitude = 77.5946
            ),
            clientMutationId = "mut-dup-77"
        )
        assertEquals("planting-existing-77", resolvedId)

        val postReq = server.takeRequest()
        assertEquals("POST", postReq.method)
        assertTrue(postReq.path!!.contains("on_conflict=client_mutation_id"))
        val getReq = server.takeRequest()
        assertEquals("GET", getReq.method)
        assertTrue(getReq.path!!.contains("client_mutation_id=eq.mut-dup-77"))
    }

    @Test
    fun googlePlayVerificationSendsExpectedPayloadAndSurfacesOwnershipErrors() = runTest {
        val futureEpoch = (System.currentTimeMillis() / 1000L) + 3600L
        val storage = InMemorySessionStorage(
            initialSession = StoredAuthSession(
                accessToken = "jwt-pay",
                refreshToken = "ref-pay",
                expiresAtEpochSec = futureEpoch,
                userId = "uid-pay",
                email = "pro@treequill.app"
            )
        )
        val client = createClient(storage)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"ok":true,"plan":"pro","status":"active"}""")
        )
        client.verifyGooglePlaySubscription(
            purchaseToken = "tok-play-xyz",
            productId = "treequill_pro_yearly",
            packageName = "dev.treequill.app"
        )
        val verifyReq = server.takeRequest()
        assertEquals("/functions/v1/verify-play-subscription", verifyReq.path)
        assertEquals("Bearer jwt-pay", verifyReq.getHeader("Authorization"))
        val bodyText = verifyReq.body.readUtf8()
        assertTrue(bodyText.contains("tok-play-xyz"))
        assertTrue(bodyText.contains("treequill_pro_yearly"))

        // Verify cross-account rejection from backend returns BackendApiException(403)
        server.enqueue(
            MockResponse().setResponseCode(403).setBody(
                """{"error":"This Google Play subscription is bound to a different Treequill account."}"""
            )
        )
        var captured: BackendApiException? = null
        try {
            client.verifyGooglePlaySubscription("tok-other", "treequill_pro_monthly", "dev.treequill.app")
        } catch (ex: BackendApiException) {
            captured = ex
        }
        assertNotNull(captured)
        assertEquals(403, captured?.statusCode)
    }

    @Test
    fun buildsTodayCareChecklistAndRedactsPiiFromCrashReports() {
        val today = LocalDate.of(2026, 12, 25)
        val youngTree = PlantingRecord(
            id = "p-young",
            customSpeciesName = "Peepal",
            condition = PlantCondition.SAPLING,
            treesCount = 2,
            plantingDate = "2026-12-01",
            plantingPhotos = listOf(PlantingPhotoDto(plantingId = "p-young", storagePath = "u/p/1.jpg", mimeType = "image/jpeg"))
        )
        val matureTree = PlantingRecord(
            id = "p-mature",
            customSpeciesName = "Mango",
            condition = PlantCondition.MATURE_TREE,
            treesCount = 1,
            plantingDate = "2026-12-01"
        )
        val overdueReminder = ReminderDto(
            id = "r-1",
            plantingId = null,
            type = ReminderType.WATERING,
            title = "Water backyard Neem",
            scheduledFor = "2026-12-23T09:00:00Z",
            status = "pending"
        )
        val futureReminder = ReminderDto(
            id = "r-future",
            plantingId = "p-young",
            type = ReminderType.CHECKIN,
            title = "Future check-in",
            scheduledFor = "2027-01-10T09:00:00Z",
            status = "pending"
        )

        val tasks = CareCheckInHelper.buildTodayCareTasks(
            plantings = listOf(youngTree, matureTree),
            reminders = listOf(futureReminder, overdueReminder),
            today = today
        )
        assertEquals(2, tasks.size)
        assertEquals(CareUrgency.OVERDUE, tasks[0].urgency)
        assertEquals("Water backyard Neem", tasks[0].title)
        assertEquals(CareUrgency.SUGGESTED_CHECKIN, tasks[1].urgency)
        assertEquals("p-young", tasks[1].plantingRecord?.id)

        val rawStack = "Failed for planter@example.com with Bearer eyJhbGciOi.payload123.sig at 12.97164, 77.59462"
        val clean = CrashReporter.redactSensitiveText(rawStack)
        assertFalse(clean.contains("planter@example.com"))
        assertFalse(clean.contains("eyJhbGciOi"))
        assertFalse(clean.contains("12.97164"))

        val parsedDsn = CrashReporter.parseSentryEndpoint("https://abc123@o100.ingest.sentry.io/4567")
        assertNotNull(parsedDsn)
        assertEquals("https://o100.ingest.sentry.io/api/4567/store/", parsedDsn?.first)
    }
}
