package com.sketchide.app.file

import com.sketchide.app.util.Op
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileOperationsTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private lateinit var ops: FileOperations

    @Before fun setUp() {
        root = tmp.newFolder("proj")
        ops = FileOperations(root)
    }

    private fun ok(op: Op<File>): File = (op as Op.Ok).value

    @Test fun createsFileAndFolder() {
        val f = ok(ops.createFile(root, "Main.java"))
        val d = ok(ops.createFolder(root, "res"))
        assertTrue(f.isFile && d.isDirectory)
    }

    @Test fun doesNotOverwriteOnCreate() {
        val f = ok(ops.createFile(root, "a.txt")); f.writeText("keep")
        assertTrue(ops.createFile(root, "a.txt") is Op.Err)
        assertTrue(ops.createFolder(root, "a.txt") is Op.Err)
        assertEquals("keep", f.readText())
    }

    @Test fun rejectsBadNamesAndOutsideParents() {
        assertTrue(ops.createFile(root, "") is Op.Err)
        assertTrue(ops.createFile(root, "a/b") is Op.Err)
        assertTrue(ops.createFile(root, "..") is Op.Err)
        assertTrue(ops.createFile(tmp.newFolder("elsewhere"), "x.txt") is Op.Err)
    }

    @Test fun renamePreservesContent() {
        val f = ok(ops.createFile(root, "a.txt")); f.writeText("hello")
        val r = ok(ops.rename(f, "b.txt"))
        assertEquals("hello", r.readText())
        assertFalse(f.exists())
        ok(ops.createFile(root, "c.txt"))
        assertTrue(ops.rename(r, "c.txt") is Op.Err)
    }

    @Test fun duplicateCopyAndMoveKeepContent() {
        val f = ok(ops.createFile(root, "Main.java")); f.writeText("class A {}")
        val dup = ok(ops.duplicate(f))
        assertEquals("Main copy.java", dup.name)
        assertEquals("class A {}", dup.readText())
        assertEquals("Main copy 2.java", ok(ops.duplicate(f)).name)

        val dir = ok(ops.createFolder(root, "sub"))
        val copied = ok(ops.copy(f, dir))
        assertEquals("class A {}", copied.readText())
        assertTrue(f.exists())

        val moved = ok(ops.move(dup, dir))
        assertEquals("class A {}", moved.readText())
        assertFalse(dup.exists())
    }

    @Test fun moveDoesNotOverwriteAndCopyGetsUniqueName() {
        val dir = ok(ops.createFolder(root, "sub"))
        val a = ok(ops.createFile(root, "a.txt")); a.writeText("root")
        File(dir, "a.txt").writeText("sub")
        assertTrue(ops.move(a, dir) is Op.Err)
        assertEquals("sub", File(dir, "a.txt").readText())
        assertEquals("a copy.txt", ok(ops.copy(a, dir)).name)
    }

    @Test fun cannotCopyOrMoveFolderIntoItself() {
        val dir = ok(ops.createFolder(root, "sub"))
        val inner = ok(ops.createFolder(dir, "inner"))
        assertTrue(ops.move(dir, inner) is Op.Err)
        assertTrue(ops.copy(dir, inner) is Op.Err)
        assertTrue(dir.isDirectory)
    }

    @Test fun deleteNeedsConfirmationAndProtectsRoot() {
        val f = ok(ops.createFile(root, "a.txt"))
        assertTrue(ops.delete(f, confirmed = false) is Op.Err)
        assertTrue(f.exists())
        assertTrue(ops.delete(root, confirmed = true) is Op.Err)
        assertTrue(root.isDirectory)
        assertTrue(ops.delete(f, confirmed = true) is Op.Ok)
        assertFalse(f.exists())
        val outside = tmp.newFile("outside.txt")
        assertTrue(ops.delete(outside, confirmed = true) is Op.Err)
        assertTrue(outside.exists())
    }

    @Test fun deletesFoldersRecursively() {
        val d = ok(ops.createFolder(root, "d"))
        File(d, "x.txt").writeText("x")
        assertTrue(ops.delete(d, true) is Op.Ok)
        assertFalse(d.exists())
    }

    @Test fun detailsReportSizeAndType() {
        val f = ok(ops.createFile(root, "a.kt")); f.writeText("12345")
        val d = (ops.details(f) as Op.Ok).value
        assertEquals(5L, d.sizeBytes)
        assertEquals(FileType.KOTLIN, d.type)
    }

    // ---- listing ----
    @Test fun listingSortsFoldersFirstAndByNameDateType() {
        ok(ops.createFolder(root, "zdir"))
        val b = ok(ops.createFile(root, "b.xml")); b.setLastModified(1_000_000)
        val a = ok(ops.createFile(root, "a.java")); a.setLastModified(5_000_000)
        val c = ok(ops.createFile(root, "C.kt")); c.setLastModified(3_000_000)
        assertEquals(listOf("zdir", "a.java", "b.xml", "C.kt"), FileListing.list(root, FileSort.NAME).map { it.name })
        assertEquals(listOf("zdir", "a.java", "C.kt", "b.xml"), FileListing.list(root, FileSort.DATE).map { it.name })
        assertEquals(listOf("zdir", "a.java", "C.kt", "b.xml"), FileListing.list(root, FileSort.TYPE).map { it.name })
    }

    @Test fun listingFiltersAndHidesMetadata() {
        ok(ops.createFolder(root, ".sketchide"))
        ok(ops.createFile(root, "Main.java"))
        ok(ops.createFile(root, "readme.md"))
        assertEquals(listOf("Main.java", "readme.md"), FileListing.list(root, FileSort.NAME).map { it.name })
        assertEquals(listOf("Main.java"), FileListing.list(root, FileSort.NAME, "main").map { it.name })
    }

    @Test fun searchFindsNestedFiles() {
        val d = ok(ops.createFolder(root, "src")); ok(ops.createFile(d, "MainActivity.kt"))
        ok(ops.createFile(root, "other.txt"))
        assertEquals(listOf("MainActivity.kt"), FileListing.search(root, "mainact").map { it.name })
        assertTrue(FileListing.search(root, "").isEmpty())
    }

    @Test fun flattenExpandsOnlyOpenFolders() {
        val d = ok(ops.createFolder(root, "src")); ok(ops.createFile(d, "A.java"))
        val closed = FileListing.flatten(root, emptySet(), FileSort.NAME)
        assertEquals(listOf("src"), closed.map { it.file.name })
        val open = FileListing.flatten(root, setOf(d.path), FileSort.NAME)
        assertEquals(listOf("src" to 0, "A.java" to 1), open.map { it.file.name to it.depth })
    }

    @Test fun breadcrumbsFromRoot() {
        val d = ok(ops.createFolder(root, "a")); val e = ok(ops.createFolder(d, "b"))
        assertEquals(listOf("P", "a", "b"), FileListing.breadcrumbs(root, e, "P").map { it.first })
    }

    @Test fun fileTypesByExtension() {
        assertEquals(FileType.JAVA, FileType.ofName("A.java"))
        assertEquals(FileType.KOTLIN, FileType.ofName("A.kt"))
        assertEquals(FileType.GRADLE, FileType.ofName("build.gradle"))
        assertEquals(FileType.KTS, FileType.ofName("build.gradle.kts"))
        assertEquals(FileType.IMAGE, FileType.ofName("x.WEBP"))
        assertEquals(FileType.ARCHIVE, FileType.ofName("lib.aar"))
        assertEquals(FileType.OTHER, FileType.ofName("noext"))
        assertTrue(FileType.XML.isText && !FileType.IMAGE.isText)
    }
}
