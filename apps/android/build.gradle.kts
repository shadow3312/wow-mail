plugins {
    id("com.android.application") version "8.12.0" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    // Screenshots (./gradlew -Pscreens :app:recordPaparazziDebug), off in normal builds.
    id("app.cash.paparazzi") version "2.0.0-alpha02" apply false
}
