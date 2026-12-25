import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

fun resolveConfigValue(key: String, vararg envFallbacks: String): String {
    val prop = (project.findProperty(key) as? String)?.trim().orEmpty()
    if (prop.isNotEmpty()) return prop

    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        val props = Properties()
        localPropsFile.inputStream().use { props.load(it) }
        val lp = props.getProperty(key)?.trim().orEmpty()
        if (lp.isNotEmpty()) return lp
    }

    val envFile = rootProject.file("../.env")
    if (envFile.exists()) {
        val line = envFile.readLines()
            .map { it.trim() }
            .firstOrNull { !it.startsWith("#") && it.startsWith("$key=") }
        if (line != null) {
            return line.substringAfter("=").trim().trim('"', '\'')
        }
    }

    for (name in listOf(key, *envFallbacks)) {
        val envVal = System.getenv(name)?.trim().orEmpty()
        if (envVal.isNotEmpty()) return envVal
    }
    return ""
}

fun escapeBuildConfigString(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val supabaseUrl = resolveConfigValue("PUBLIC_SUPABASE_URL", "SUPABASE_URL")
val supabaseAnonKey = resolveConfigValue("PUBLIC_SUPABASE_ANON_KEY", "SUPABASE_ANON_KEY")
val siteUrl = resolveConfigValue("PUBLIC_SITE_URL", "SITE_URL").ifBlank { "https://treequill.pages.dev" }
val stripeProMonthly = resolveConfigValue("PUBLIC_STRIPE_PRO_MONTHLY_LINK")
val stripeProYearly = resolveConfigValue("PUBLIC_STRIPE_PRO_YEARLY_LINK")
val stripeTeamMonthly = resolveConfigValue("PUBLIC_STRIPE_TEAM_MONTHLY_LINK")
val stripeTeamYearly = resolveConfigValue("PUBLIC_STRIPE_TEAM_YEARLY_LINK")
val stripePortalUrl = resolveConfigValue("PUBLIC_STRIPE_PORTAL_URL")
val razorpayEnabled = resolveConfigValue("PUBLIC_RAZORPAY_ENABLED").equals("true", ignoreCase = true)
val razorpayProLink = resolveConfigValue("PUBLIC_RAZORPAY_PRO_LINK")
val razorpayTeamLink = resolveConfigValue("PUBLIC_RAZORPAY_TEAM_LINK")
val sentryDsn = resolveConfigValue("SENTRY_DSN")

val keystorePath = resolveConfigValue("RELEASE_KEYSTORE_PATH")
val keystorePassword = resolveConfigValue("RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = resolveConfigValue("RELEASE_KEY_ALIAS")
val releaseKeyPassword = resolveConfigValue("RELEASE_KEY_PASSWORD")
val hasReleaseSigning = keystorePath.isNotBlank() &&
    keystorePassword.isNotBlank() &&
    releaseKeyAlias.isNotBlank() &&
    releaseKeyPassword.isNotBlank() &&
    file(keystorePath).exists()

android {
    namespace = "dev.treequill.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.treequill.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 8
        versionName = "2.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "SUPABASE_URL", "\"${escapeBuildConfigString(supabaseUrl)}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${escapeBuildConfigString(supabaseAnonKey)}\"")
        buildConfigField("String", "SITE_URL", "\"${escapeBuildConfigString(siteUrl)}\"")
        buildConfigField("String", "STRIPE_PRO_MONTHLY_LINK", "\"${escapeBuildConfigString(stripeProMonthly)}\"")
        buildConfigField("String", "STRIPE_PRO_YEARLY_LINK", "\"${escapeBuildConfigString(stripeProYearly)}\"")
        buildConfigField("String", "STRIPE_TEAM_MONTHLY_LINK", "\"${escapeBuildConfigString(stripeTeamMonthly)}\"")
        buildConfigField("String", "STRIPE_TEAM_YEARLY_LINK", "\"${escapeBuildConfigString(stripeTeamYearly)}\"")
        buildConfigField("String", "STRIPE_PORTAL_URL", "\"${escapeBuildConfigString(stripePortalUrl)}\"")
        buildConfigField("boolean", "RAZORPAY_ENABLED", razorpayEnabled.toString())
        buildConfigField("String", "RAZORPAY_PRO_LINK", "\"${escapeBuildConfigString(razorpayProLink)}\"")
        buildConfigField("String", "RAZORPAY_TEAM_LINK", "\"${escapeBuildConfigString(razorpayTeamLink)}\"")
        buildConfigField("String", "SENTRY_DSN", "\"${escapeBuildConfigString(sentryDsn)}\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.android.billingclient:billing-ktx:7.1.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
