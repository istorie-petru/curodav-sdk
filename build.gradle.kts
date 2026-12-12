plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// One version for every app (release.properties, release-names.txt): "6.5.5.0" with the code name "Focșani".
// versionCode = release * 1,000,000 + web major * 10,000 + minor * 100 + patch, so it always rises.
val curodavRelease = java.util.Properties().apply { rootProject.file("release.properties").inputStream().use { load(it) } }
val releaseNumber = curodavRelease.getProperty("release").trim().toInt()
val webVersion = curodavRelease.getProperty("web").trim()
val releaseNames = rootProject.file("release-names.txt").readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
val codeName = releaseNames[(releaseNumber - 1) % releaseNames.size]
val (webMajor, webMinor, webPatch) = webVersion.split(".").map { it.toInt() }
require(webMinor < 100 && webPatch < 100) { "web version parts must stay under 100" }
val curodavVersionName = "$releaseNumber.$webVersion"
val curodavVersionCode = releaseNumber * 1_000_000 + webMajor * 10_000 + webMinor * 100 + webPatch

subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
            defaultConfig {
                versionCode = curodavVersionCode
                versionName = curodavVersionName
                // Read by CurodavRelease in design-system (meta-data in its manifest).
                manifestPlaceholders["curodavCodeName"] = codeName
                manifestPlaceholders["curodavRelease"] = releaseNumber.toString()
                manifestPlaceholders["curodavWeb"] = webVersion
                manifestPlaceholders["curodavMinServer"] = curodavRelease.getProperty("minServer").trim()
                manifestPlaceholders["curodavReleased"] = curodavRelease.getProperty("released").orEmpty().trim()
            }
        }
    }
}

// Every APK that changed is also copied to apk/<version>-<date>/ (debug builds to apk/debug/<version>-<date>/), so a
// day's folder holds only the apps that need updating on the phone.
subprojects {
    val app = name
    plugins.withId("com.android.application") {
        extensions.getByType(com.android.build.api.variant.ApplicationAndroidComponentsExtension::class.java).onVariants { variant ->
            val type = variant.name
            val cap = type.replaceFirstChar { it.uppercase() }
            val version = variant.outputs.first().versionName
            val built = layout.buildDirectory.dir("outputs/apk/$type")
            val root = rootProject.layout.projectDirectory.dir("apk").asFile
            val folder = if (type == "release") root else root.resolve(type)
            val keep = tasks.register("keep${cap}Apk") {
                // Depending on the assemble task keeps a failed build from copying an older APK.
                dependsOn("assemble$cap")
                doLast {
                    built.get().asFile.listFiles { file -> file.extension == "apk" }.orEmpty().forEach { apk ->
                        val suffix = (if (type == "release") "" else "-$type") + (if ("unsigned" in apk.name) "-unsigned" else "")
                        val name = "curodav-$app-${version.get()}$suffix.apk"
                        val last = folder.listFiles { file -> file.isDirectory }.orEmpty()
                            .map { it.resolve(name) }.filter { it.isFile }.maxByOrNull { it.lastModified() }
                        if (last != null && last.readBytes().contentEquals(apk.readBytes())) {
                            logger.lifecycle("APK: $app unchanged since ${last.relativeTo(rootDir)}")
                        } else {
                            val target = folder.resolve("${version.get()}-${java.time.LocalDate.now()}/$name")
                            apk.copyTo(target, overwrite = true)
                            logger.lifecycle("APK: ${target.relativeTo(rootDir)}")
                        }
                    }
                }
            }
            tasks.matching { it.name == "assemble$cap" }.configureEach { finalizedBy(keep) }
        }
    }
}
