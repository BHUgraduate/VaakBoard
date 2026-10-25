import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins { kotlin("jvm") }

repositories { mavenCentral() }

dependencies { testImplementation(kotlin("test")) }

// Android-compatible bytecode: the core must stay free of Android and JVM-only APIs.
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
tasks.withType<KotlinCompile>().configureEach { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
tasks.test { useJUnitPlatform(); maxHeapSize = "512m" }
