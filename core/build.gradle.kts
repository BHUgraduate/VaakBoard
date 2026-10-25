import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins { kotlin("multiplatform") }

repositories { mavenCentral() }

kotlin {
    // Android (and the unit tests on any machine) use the JVM target.
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

    // Apple targets only build on macOS; on other hosts Gradle skips them (kotlin.native.ignoreDisabledTargets=true).
    val xcf = XCFramework("VaakCore")
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework { baseName = "VaakCore"; isStatic = true; xcf.add(this) }
    }
    macosArm64()   // lets the whole test suite run natively on a Mac CI runner without booting a simulator

    sourceSets {
        commonTest.dependencies { implementation(kotlin("test")) }
        // the dictionaries live once, in commonMain/resources: bundled into the JVM jar automatically, and into the iOS app by XcodeGen
    }
}

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
tasks.withType<Test>().configureEach { maxHeapSize = "512m" }
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    environment("VAAKBOARD_RESOURCES", layout.projectDirectory.dir("src/commonMain/resources").asFile.absolutePath)
}
