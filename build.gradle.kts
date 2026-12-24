// El complemento de Compose fija la versión de Kotlin que usa el Kotlin integrado de AGP.
plugins {
    id("com.android.application") version "9.2.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}
