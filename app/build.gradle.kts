plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val signRelease = providers.gradleProperty("gymnoteSignRelease").map(String::toBoolean).orElse(false)

android {
    namespace = "com.gymnote.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.heforgor.gymnote"
        minSdk = 26
        targetSdk = 35
        versionCode = 26
        versionName = "1.0.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    sourceSets["androidTest"].assets.srcDir("schemas")

    if (signRelease.get()) {
        val releaseSigning = signingConfigs.create("approvedRelease") {
            fun required(name: String): String = providers.environmentVariable(name).orNull
                ?: error("Missing signing configuration: $name")
            storeFile = file(required("GYMNOTE_SIGNING_STORE"))
            storePassword = required("GYMNOTE_SIGNING_STORE_PASSWORD")
            keyAlias = required("GYMNOTE_SIGNING_ALIAS")
            keyPassword = required("GYMNOTE_SIGNING_KEY_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = releaseSigning
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

val productionDataRoots = listOf("main", "release").flatMap { name ->
    val sourceSet = android.sourceSets.getByName(name)
    sourceSet.assets.srcDirs + sourceSet.res.srcDirs + sourceSet.resources.srcDirs
}
val verifyProductionData by tasks.registering {
    group = "verification"
    description = "Checks production resources for imported workout data and verifies the built-in catalog."
    inputs.files(productionDataRoots)
    doLast {
        val privateData = productionDataRoots.flatMap { directory ->
            directory.walkTopDown().filter(File::isFile).filter { file ->
                val name = file.name.lowercase()
                file.extension.lowercase() in setOf("csv", "db", "sqlite", "sqlite3", "zip") ||
                    name.endsWith("-wal") || name.endsWith("-shm") || name.endsWith("-journal")
            }.toList()
        }
        check(privateData.isEmpty()) {
            "Move development CSV, databases and backup archives to test source sets: ${privateData.joinToString { it.name }}"
        }

        val parser = groovy.json.JsonSlurper()
        val catalog = parser.parse(file("src/main/assets/catalog/exercises.json")) as List<*>
        val ids = catalog.map { row ->
            row as Map<*, *>
            check(row["custom"] != true && (row["id"] as? String)?.matches(Regex("[0-9]{4}")) == true) {
                "The production catalog may only contain built-in exercise IDs."
            }
            row["id"]
        }
        val mediaIds = parser.parse(file("src/main/assets/catalog/exercise-media-ids.json")) as Map<*, *>
        check(ids.size == 1324 && ids.size == ids.toSet().size && ids.toSet() == mediaIds.keys) {
            "The production catalog and exercise media map must contain the same 1,324 built-in IDs."
        }
        val reviewed = parser.parse(file("src/main/assets/catalog/reviewed-exercises.json")) as List<*>
        val reviewedIds = reviewed.map { item ->
            val row = item as Map<*, *>
            val id = row["registeredId"] as String
            val sourceId = row["sourceId"] as String
            check(row["custom"] != true && if (id.startsWith("exercises-dataset:")) {
                id == sourceId && id.substringAfter(':') in ids
            } else {
                id == "gymnote-" + sourceId.substringAfter(':') &&
                    (sourceId.startsWith("gymnote:") || sourceId.startsWith("gymnote-reviewed:"))
            })
            check(listOf("nameKo", "nameEn", "categoryKo", "equipmentKo", "targetKo", "instructionsKo", "instructionsEn", "aliases")
                .all { (row[it] as? String).orEmpty().isNotBlank() })
            id
        }
        check(reviewedIds.size == 20 && reviewedIds.toSet().size == 20)
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyProductionData) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.room:room-testing:2.7.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
