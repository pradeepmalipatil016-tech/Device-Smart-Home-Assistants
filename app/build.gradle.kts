import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.serialization)
}

android {
    namespace = "com.scrollless.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.scrollless.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        val localProperties = Properties().apply {
            val file = rootProject.file("local.properties")
            if (file.isFile) file.inputStream().use { load(it) }
        }
        fun configuredValue(name: String): String =
            (providers.gradleProperty(name).orNull ?: localProperties.getProperty(name))?.trim().orEmpty()

        fun requiredSingleLineCredential(name: String): String {
            val value = configuredValue(name)
            if (value.isEmpty()) {
                throw GradleException("Missing required $name. Add it to local.properties or pass -P$name=... .")
            }
            if (value.any { it == '\n' || it == '\r' }) {
                throw GradleException("$name must be a single-line value; remove line breaks or literal \\n escapes from the credential.")
            }
            return value
        }

        fun buildConfigString(value: String): String = buildString {
            append('"')
            value.forEach { character ->
                when (character) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    '\t' -> append("\\t")
                    else -> {
                        if (character.isISOControl()) {
                            append("\\u")
                            append(character.code.toString(16).padStart(4, '0'))
                        } else {
                            append(character)
                        }
                    }
                }
            }
            append('"')
        }

        val gatewayUrl = configuredValue("N8N_GATEWAY_BASE_URL")
        val authorizedWorkflowIds = configuredValue("N8N_AUTHORIZED_WORKFLOW_IDS")
        val supabaseUrl = requiredSingleLineCredential("SUPABASE_URL")
        val supabasePublishableKey = requiredSingleLineCredential("SUPABASE_PUBLISHABLE_KEY")
        buildConfigField("String", "N8N_GATEWAY_BASE_URL", buildConfigString(gatewayUrl))
        buildConfigField("String", "N8N_AUTHORIZED_WORKFLOW_IDS", buildConfigString(authorizedWorkflowIds))
        buildConfigField("String", "SUPABASE_URL", buildConfigString(supabaseUrl))
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", buildConfigString(supabasePublishableKey))
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.functions)
    implementation(libs.ktor.client.android)
    implementation(libs.kotlinx.serialization.json)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
