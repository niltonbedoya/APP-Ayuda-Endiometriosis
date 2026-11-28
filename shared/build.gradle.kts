import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    val xcf = XCFramework("Shared")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            xcf.add(this)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}



// Golden vectors live outside the module so every platform (Kotlin, Swift, TS) reads the same files.
tasks.named<Test>("jvmTest") {
    systemProperty("vectorsDir", rootProject.file("shared/contracts/vectors").absolutePath)
    inputs.dir(rootProject.file("shared/contracts/vectors"))
    // JSON Schemas exported from the Zod contracts; the Kotlin mirrors are checked against them.
    systemProperty("schemasDir", rootProject.file("shared/contracts/schemas").absolutePath)
    inputs.dir(rootProject.file("shared/contracts/schemas"))
    inputs.dir(rootProject.file("shared/contracts/catalog"))
    // Curated knowledge content (P7-S1), one file per locale; a content edit reruns the structural checks.
    systemProperty("knowledgeDir", rootProject.file("shared/contracts/catalog/knowledge").absolutePath)
    inputs.dir(rootProject.file("shared/contracts/catalog/knowledge"))
}
