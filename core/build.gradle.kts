// Lógica común de Tansu (Nostr, criptografía, datos de apps), sin Android. Se prueba con tests JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(libs.okhttp)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Relé ws:// de prueba en 127.0.0.1 (TAN-009)
    testImplementation(libs.okhttp.mockwebserver)
}

tasks.test {
    // En Actions, el motivo de una prueba fallida sale en el registro
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
