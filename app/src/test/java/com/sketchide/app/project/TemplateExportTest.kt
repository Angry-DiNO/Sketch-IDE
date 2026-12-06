package com.sketchide.app.project

import org.junit.Test
import java.io.File

/**
 * Writes one complete project per template/language into build/generated-projects so CI can
 * build each of them with Gradle (see .github/workflows/build-apk.yml, job verify-templates).
 */
class TemplateExportTest {
    @Test fun exportAllTemplates() {
        val wrapperDir = File("src/main/assets/wrapper")
        val wrapper = WrapperFiles(
            File(wrapperDir, "gradlew").readBytes(),
            File(wrapperDir, "gradlew.bat").readBytes(),
            File(wrapperDir, "gradle-wrapper.jar").readBytes(),
        )
        val out = File("build/generated-projects").apply { deleteRecursively(); mkdirs() }
        for (t in ProjectTemplate.entries) for (lang in ProjectLanguage.entries) {
            if (t.forcedLanguage != null && t.forcedLanguage != lang) continue
            val name = "${t.name}-${lang.name}"
            val spec = NewProjectSpec("Gen ${t.label}", "com.example.gen", lang, 24, 35, t)
            TemplateGenerator.generate(File(out, name), spec, wrapper)
        }
    }
}
