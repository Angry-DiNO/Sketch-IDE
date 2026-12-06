package com.sketchide.app.project

import com.sketchide.app.designer.ParseResult
import com.sketchide.app.designer.XmlParser
import com.sketchide.app.util.Op
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ProjectManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 1000L
    private fun repo(): ProjectRepository =
        ProjectRepository(DirectoryProjectStorage(File(tmp.root, "projects")), clock = { now++ })

    private fun spec(
        name: String = "My App", pkg: String = "com.example.myapp", lang: ProjectLanguage = ProjectLanguage.JAVA,
        template: ProjectTemplate = ProjectTemplate.BASIC, min: Int = 24, target: Int = 35,
    ) = NewProjectSpec(name, pkg, lang, min, target, template)

    // ---- validation ----
    @Test fun validatesProjectNames() {
        assertNull(ProjectValidator.nameError("My App"))
        assertNull(ProjectValidator.nameError("app-2_x.y"))
        assertNotNull(ProjectValidator.nameError(""))
        assertNotNull(ProjectValidator.nameError(" lead"))
        assertNotNull(ProjectValidator.nameError("a/b"))
        assertNotNull(ProjectValidator.nameError(".hidden"))
        assertNotNull(ProjectValidator.nameError("x".repeat(51)))
        assertNotNull(ProjectValidator.nameError("CON"))
    }

    @Test fun validatesPackageNames() {
        assertNull(ProjectValidator.packageError("com.example.app"))
        assertNotNull(ProjectValidator.packageError("app"))
        assertNotNull(ProjectValidator.packageError("com.Example.app"))
        assertNotNull(ProjectValidator.packageError("com.1abc.app"))
        assertNotNull(ProjectValidator.packageError("com.example.class"))
        assertNotNull(ProjectValidator.packageError("com..app"))
    }

    @Test fun validatesSdkAndTemplateLanguage() {
        assertNull(ProjectValidator.sdkError(21, 35))
        assertNotNull(ProjectValidator.sdkError(30, 28))
        assertNotNull(ProjectValidator.sdkError(10, 35))
        assertTrue(ProjectValidator.validate(spec(template = ProjectTemplate.KOTLIN, lang = ProjectLanguage.JAVA)) is Op.Err)
        assertTrue(ProjectValidator.validate(spec(template = ProjectTemplate.KOTLIN, lang = ProjectLanguage.KOTLIN)) is Op.Ok)
    }

    @Test fun suggestsPackageFromName() {
        assertEquals("com.example.myapp", ProjectValidator.suggestPackage("My App"))
        assertEquals("com.example.app123", ProjectValidator.suggestPackage("123"))
        assertNull(ProjectValidator.packageError(ProjectValidator.suggestPackage("Ünï Test!")))
    }

    // ---- creation ----
    @Test fun createsJavaProjectWithValidStructure() {
        val r = repo()
        val info = (r.create(spec()) as Op.Ok).value
        val d = info.dir
        assertTrue(File(d, "settings.gradle").isFile)
        assertTrue(File(d, "build.gradle").isFile)
        assertTrue(File(d, "gradle/wrapper/gradle-wrapper.properties").isFile)
        assertTrue(File(d, "app/build.gradle").readText().contains("namespace 'com.example.myapp'"))
        assertTrue(File(d, "app/build.gradle").readText().contains("minSdk 24"))
        assertTrue(File(d, "app/src/main/AndroidManifest.xml").isFile)
        assertTrue(File(d, "app/src/main/java/com/example/myapp/MainActivity.java").isFile)
        assertTrue(File(d, "app/src/main/res/layout/activity_main.xml").isFile)
        assertTrue(File(d, "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml").isFile)
        assertEquals("My App", info.name)
        assertEquals(ProjectLanguage.JAVA, info.language)
        assertEquals(ProjectTemplate.BASIC, info.template)
    }

    @Test fun createsKotlinProject() {
        val info = (repo().create(spec(lang = ProjectLanguage.KOTLIN)) as Op.Ok).value
        assertTrue(File(info.dir, "app/src/main/java/com/example/myapp/MainActivity.kt").isFile)
        assertTrue(File(info.dir, "app/build.gradle").readText().contains("org.jetbrains.kotlin.android"))
        assertTrue(File(info.dir, "build.gradle").readText().contains("kotlin.android"))
    }

    @Test fun includesWrapperWhenProvided() {
        val r = ProjectRepository(
            DirectoryProjectStorage(File(tmp.root, "p")),
            wrapper = { WrapperFiles(byteArrayOf(1), byteArrayOf(2), byteArrayOf(3)) },
        )
        val info = (r.create(spec()) as Op.Ok).value
        assertTrue(File(info.dir, "gradlew").canExecute())
        assertTrue(File(info.dir, "gradle/wrapper/gradle-wrapper.jar").isFile)
    }

    @Test fun refusesToOverwriteExistingProject() {
        val r = repo()
        assertTrue(r.create(spec()) is Op.Ok)
        val marker = File(r.root(), "My App/marker.txt").apply { writeText("keep") }
        val second = r.create(spec(name = "my app"))
        assertTrue(second is Op.Err)
        assertEquals("keep", marker.readText())
    }

    @Test fun rejectsInvalidSpecWithoutCreatingFiles() {
        val r = repo()
        assertTrue(r.create(spec(pkg = "bad")) is Op.Err)
        assertEquals(0, r.list().size)
        assertEquals(0, r.root().listFiles()!!.size)
    }

    @Test fun everyTemplateGeneratesParseableXmlAndExpectedCode() {
        for (t in ProjectTemplate.entries) {
            for (lang in ProjectLanguage.entries) {
                if (t.forcedLanguage != null && t.forcedLanguage != lang) continue
                val dir = tmp.newFolder("t-${t.name}-${lang.name}")
                TemplateGenerator.generate(dir, spec(template = t, lang = lang), null)
                dir.walkTopDown().filter { it.isFile && it.extension == "xml" }.forEach {
                    val r = XmlParser.parse(it.readText())
                    assertTrue("${t.name}/${it.name}: $r", r is ParseResult.Ok)
                }
                val main = dir.walkTopDown().first { it.name.startsWith("MainActivity.") }.readText()
                assertTrue(main.startsWith("package com.example.myapp"))
                if (lang == ProjectLanguage.JAVA) assertFalse("Java output must not use lambdas (${t.name})", main.contains("->"))
                assertTrue(main.contains("setContentView(R.layout.activity_main)"))
            }
        }
    }

    @Test fun javaTemplateUsesAnonymousInnerClass() {
        val dir = tmp.newFolder("j")
        TemplateGenerator.generate(dir, spec(template = ProjectTemplate.JAVA), null)
        val main = dir.walkTopDown().first { it.name == "MainActivity.java" }.readText()
        assertTrue(main.contains("new View.OnClickListener()"))
    }

    @Test fun webViewTemplateBundlesHtml() {
        val dir = tmp.newFolder("w")
        TemplateGenerator.generate(dir, spec(template = ProjectTemplate.WEBVIEW), null)
        assertTrue(File(dir, "app/src/main/assets/index.html").isFile)
    }

    // ---- rename / duplicate / delete / recent ----
    @Test fun renamesProject() {
        val r = repo()
        val info = (r.create(spec()) as Op.Ok).value
        val renamed = (r.rename(info, "Renamed") as Op.Ok).value
        assertEquals("Renamed", renamed.name)
        assertTrue(File(r.root(), "Renamed/app/build.gradle").isFile)
        assertFalse(File(r.root(), "My App").exists())
        assertEquals(listOf("Renamed"), r.list().map { it.name })
    }

    @Test fun renameRejectsTakenAndInvalidNames() {
        val r = repo()
        val a = (r.create(spec(name = "A")) as Op.Ok).value
        r.create(spec(name = "B", pkg = "com.example.b"))
        assertTrue(r.rename(a, "B") is Op.Err)
        assertTrue(r.rename(a, "bad/name") is Op.Err)
        assertTrue(File(r.root(), "A").isDirectory)
    }

    @Test fun duplicatesProjectWithUniqueName() {
        val r = repo()
        val info = (r.create(spec()) as Op.Ok).value
        val c1 = (r.duplicate(info) as Op.Ok).value
        val c2 = (r.duplicate(info) as Op.Ok).value
        assertEquals("My App copy", c1.name)
        assertEquals("My App copy 2", c2.name)
        assertTrue(File(c1.dir, "app/build.gradle").isFile)
        assertEquals(3, r.list().size)
    }

    @Test fun deleteRequiresConfirmation() {
        val r = repo()
        val info = (r.create(spec()) as Op.Ok).value
        assertTrue(r.delete(info, confirmed = false) is Op.Err)
        assertTrue(info.dir.isDirectory)
        assertTrue(r.delete(info, confirmed = true) is Op.Ok)
        assertFalse(info.dir.exists())
    }

    @Test fun neverDeletesOutsideProjectsRoot() {
        val r = repo()
        val outside = tmp.newFolder("outside")
        val fake = ProjectInfo(outside, "x", "a.b", ProjectLanguage.JAVA, null, 21, 35, 0, 0)
        assertTrue(r.delete(fake, confirmed = true) is Op.Err)
        assertTrue(outside.isDirectory)
        val rootAsProject = fake.copy(dir = r.root())
        assertTrue(r.delete(rootAsProject, confirmed = true) is Op.Err)
    }

    @Test fun recentProjectsSurviveRestartAndHideMissingFolders() {
        val storage = DirectoryProjectStorage(File(tmp.root, "projects"))
        val r1 = ProjectRepository(storage, clock = { now++ })
        val a = (r1.create(spec(name = "A")) as Op.Ok).value
        val b = (r1.create(spec(name = "B", pkg = "com.example.b")) as Op.Ok).value
        r1.touch(a)
        r1.touch(b)
        r1.touch(a)
        val r2 = ProjectRepository(storage, clock = { now++ }) // simulates an app restart
        assertEquals(listOf("A", "B"), r2.recent().map { it.name })
        b.dir.deleteRecursively() // moved/deleted outside the app
        assertEquals(listOf("A"), r2.recent().map { it.name })
        assertTrue(r2.touch(b) is Op.Err)
    }

    @Test fun searchAndSort() {
        val r = repo()
        r.create(spec(name = "Zeta"))
        r.create(spec(name = "alpha", pkg = "com.example.alpha"))
        val all = r.list()
        assertEquals(listOf("alpha", "Zeta"), ProjectListing.filterAndSort(all, "", ProjectSort.NAME).map { it.name })
        assertEquals(listOf("Zeta"), ProjectListing.filterAndSort(all, "zet", ProjectSort.NAME).map { it.name })
        assertEquals(listOf("alpha"), ProjectListing.filterAndSort(all, "example.alpha", ProjectSort.RECENT).map { it.name })
        assertEquals("alpha", ProjectListing.filterAndSort(all, "", ProjectSort.CREATED).first().name)
    }

    @Test fun updatesSdkInMetadataAndGradle() {
        val r = repo()
        val info = (r.create(spec(min = 21, target = 34)) as Op.Ok).value
        val updated = (r.updateSdk(info, 26, 35, rewriteGradle = true) as Op.Ok).value
        assertEquals(26, updated.minSdk)
        val g = File(info.dir, "app/build.gradle").readText()
        assertTrue(g.contains("minSdk 26") && g.contains("targetSdk 35"))
        assertTrue(r.updateSdk(info, 30, 28, true) is Op.Err)
        assertEquals("minSdk = 28", ProjectRepository.rewriteSdk("minSdk = 21", 28, 35))
    }

    // ---- import ----
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((n, c) in entries) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() }
        }
        return bos.toByteArray()
    }

    @Test fun importsZipProjectAndUnwrapsTopFolder() {
        val r = repo()
        val temp = r.newTempDir()
        val ok = ZipExtractor.extract(
            zip("Proj-main/settings.gradle" to "include ':app'", "Proj-main/app/src/main/AndroidManifest.xml" to "<manifest/>").inputStream(),
            temp,
        )
        assertTrue(ok is Op.Ok)
        val info = (r.importDirectory(temp, "Proj-main") as Op.Ok).value
        assertEquals("Proj-main", info.name)
        assertTrue(File(info.dir, "settings.gradle").isFile)
        assertFalse(temp.exists())
    }

    @Test fun zipSlipIsRejected() {
        val temp = tmp.newFolder("slip")
        val r = ZipExtractor.extract(zip("../evil.txt" to "x").inputStream(), temp)
        assertTrue(r is Op.Err)
        assertFalse(File(temp.parentFile, "evil.txt").exists())
    }

    @Test fun importRejectsNonAndroidFolders() {
        val r = repo()
        val temp = r.newTempDir()
        File(temp, "notes.txt").writeText("hi")
        assertTrue(r.importDirectory(temp, "Notes") is Op.Err)
    }

    @Test fun importNamesAreUniqueAndSanitised() {
        val r = repo()
        r.create(spec(name = "Dup"))
        val t = r.newTempDir()
        File(t, "settings.gradle").writeText("")
        val info = (r.importDirectory(t, "Dup") as Op.Ok).value
        assertEquals("Dup 2", info.name)
        assertEquals("a-b", ProjectRepository.sanitizeName("a/b"))
    }

    @Test fun metadataIsInferredForForeignProjects() {
        val d = tmp.newFolder("foreign")
        File(d, "app").mkdirs()
        File(d, "app/build.gradle.kts").writeText("android { namespace = \"org.demo.x\"\n defaultConfig { minSdk = 26\n targetSdk = 34 } }")
        val info = ProjectMetadata.read(d)
        assertEquals("org.demo.x", info.packageName)
        assertEquals(26, info.minSdk)
        assertEquals(34, info.targetSdk)
    }
}
