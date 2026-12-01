plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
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
