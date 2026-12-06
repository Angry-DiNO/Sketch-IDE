package com.sketchide.app.project

import java.io.File
import java.util.Properties

/** Reads and writes `.sketchide/project.properties`, inferring values for imported projects. */
object ProjectMetadata {
    const val DIR = ".sketchide"
    const val FILE = "project.properties"

    private fun metaFile(dir: File) = File(File(dir, DIR), FILE)

    fun write(info: ProjectInfo) {
        val props = Properties()
        props["name"] = info.name
        props["package"] = info.packageName
        props["language"] = info.language.name
        info.template?.let { props["template"] = it.name }
        props["minSdk"] = info.minSdk.toString()
        props["targetSdk"] = info.targetSdk.toString()
        props["createdAt"] = info.createdAt.toString()
        props["lastOpened"] = info.lastOpened.toString()
        val f = metaFile(info.dir)
        f.parentFile?.mkdirs()
        f.outputStream().use { props.store(it, "Sketch-IDE project") }
    }

    fun read(dir: File): ProjectInfo {
        val props = Properties()
        val f = metaFile(dir)
        if (f.isFile) runCatching { f.inputStream().use { props.load(it) } }
        val inferred = inferFromSources(dir)
        return ProjectInfo(
            dir = dir,
            name = props.getProperty("name") ?: dir.name,
            packageName = props.getProperty("package") ?: inferred.packageName,
            language = if (props.containsKey("language")) {
                ProjectLanguage.fromName(props.getProperty("language"))
            } else inferred.language,
            template = ProjectTemplate.fromName(props.getProperty("template")),
            minSdk = props.getProperty("minSdk")?.toIntOrNull() ?: inferred.minSdk,
            targetSdk = props.getProperty("targetSdk")?.toIntOrNull() ?: inferred.targetSdk,
            createdAt = props.getProperty("createdAt")?.toLongOrNull() ?: dir.lastModified(),
            lastOpened = props.getProperty("lastOpened")?.toLongOrNull() ?: 0L,
        )
    }

    private class Inferred(val packageName: String, val language: ProjectLanguage, val minSdk: Int, val targetSdk: Int)

    private fun inferFromSources(dir: File): Inferred {
        val gradle = listOf("app/build.gradle", "app/build.gradle.kts")
            .map { File(dir, it) }.firstOrNull { it.isFile }?.readTextSafe().orEmpty()
        val manifest = File(dir, "app/src/main/AndroidManifest.xml").takeIf { it.isFile }?.readTextSafe().orEmpty()
        val pkg = Regex("""namespace\s*=?\s*["']([^"']+)["']""").find(gradle)?.groupValues?.get(1)
            ?: Regex("""package\s*=\s*"([^"]+)"""").find(manifest)?.groupValues?.get(1)
            ?: "unknown.package"
        val min = Regex("""minSdk(?:Version)?\s*=?\s*(\d+)""").find(gradle)?.groupValues?.get(1)?.toIntOrNull() ?: 21
        val target = Regex("""targetSdk(?:Version)?\s*=?\s*(\d+)""").find(gradle)?.groupValues?.get(1)?.toIntOrNull() ?: 35
        val kotlin = gradle.contains("kotlin") ||
            File(dir, "app/src/main").walkTopDown().maxDepth(8).any { it.extension == "kt" }
        return Inferred(pkg, if (kotlin) ProjectLanguage.KOTLIN else ProjectLanguage.JAVA, min, target)
    }

    private fun File.readTextSafe(): String = runCatching { readText() }.getOrDefault("")
}
