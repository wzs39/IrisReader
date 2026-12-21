import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val pdfboxTestAssets by configurations.creating {
    isTransitive = false
}

val pdfboxTestResourcesDir = layout.buildDirectory.dir("generated/pdfboxTestResources")
val extractPdfBoxTestResources by tasks.registering {
    inputs.files(pdfboxTestAssets)
    outputs.dir(pdfboxTestResourcesDir)
    doLast {
        val dest = pdfboxTestResourcesDir.get().asFile
        dest.deleteRecursively()
        dest.mkdirs()
        copy {
            from(pdfboxTestAssets.files.map { zipTree(it) }) {
                include("assets/com/tom_roush/pdfbox/resources/**")
                eachFile {
                    path = path.removePrefix("assets/")
                }
                includeEmptyDirs = false
            }
            into(dest)
        }
    }
}

android {
    namespace = "com.iris.reader.engine.pdf"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets.getByName("test").resources.srcDir(pdfboxTestResourcesDir)

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.matching { it.name.startsWith("process") && it.name.endsWith("UnitTestJavaRes") }
    .configureEach { dependsOn(extractPdfBoxTestResources) }

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.ui)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.pdfbox.android)

    pdfboxTestAssets(libs.pdfbox.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.datastore.preferences)
}
