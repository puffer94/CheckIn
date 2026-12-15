import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * The schedule rules, shared by the Android app (through the JVM target) and the iPhone app
 * (through the Shared.framework that Xcode builds with embedAndSignAppleFrameworkForXcode).
 * Run the tests with: ./gradlew :shared:jvmTest  (or :shared:allTests on a Mac)
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm {
        // Same bytecode level as the Android app.
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    sourceSets {
        all { languageSettings.optIn("kotlin.time.ExperimentalTime") }
        commonMain.dependencies {
            api(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
