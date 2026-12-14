import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))
    testImplementation(kotlin("test"))
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)
    implementation("org.jetbrains.compose.material3:material3:1.9.0")
    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "org.quantum.blochsim.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "BlochSphereSimulator"
            packageVersion = "1.0.0"

            windows {
                menuGroup = "QuantumApp"
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
tasks.withType<Test> {
    useJUnitPlatform()
}

