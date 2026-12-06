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

class ExplorerCreateTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private lateinit var ops: FileOperations
    private lateinit var main: File

    @Before fun setUp() {
        root = tmp.newFolder("testing")
        main = File(root, "app/src/main/java").also { it.mkdirs() }
        ops = FileOperations(root)
    }

    private fun ok(r: Op<File>) = (r as Op.Ok).value
    private fun err(r: Op<File>) = (r as Op.Err).message

    @Test fun createFileInProjectRoot() {
        val f = ok(ops.createFile(root, "README.md"))
        assertEquals(root.canonicalFile, f.parentFile.canonicalFile); assertTrue(f.isFile)
    }

    @Test fun createFileInNestedFolder() {
        val f = ok(ops.createFile(main, "Main.java"))
        assertEquals(main.canonicalFile, f.parentFile.canonicalFile)
        assertFalse(File(root, "Main.java").exists())
    }

    @Test fun createFolderInProjectRoot() {
        assertTrue(ok(ops.createFolder(root, "docs")).isDirectory)
        assertTrue(File(root, "docs").isDirectory)
    }

    @Test fun createFolderInNestedFolder() {
        val d = ok(ops.createFolder(main, "util"))
        assertEquals(main.canonicalFile, d.parentFile.canonicalFile)
        assertFalse(File(root, "util").exists())
    }

    @Test fun folderMenuOffersCreateAndCreatingFromItUsesThatFolder() {
        val actions = FileMenu.actions(main, isRoot = false, hasClipboard = false)
        assertTrue(FileAction.NEW_FILE in actions && FileAction.NEW_FOLDER in actions)
        assertFalse(FileAction.PASTE in actions)
        // The explorer passes the tapped folder as destination: the file must land there, not in the root.
        val created = ok(ops.createFile(main, "FromMenu.kt"))
        assertEquals(main.canonicalPath, created.parentFile.canonicalPath)
        assertFalse(File(root, "FromMenu.kt").exists())
    }

    @Test fun folderMenuHasAllTenActionsWithClipboard() {
        val a = FileMenu.actions(main, false, true)
        assertEquals(
            listOf(FileAction.OPEN, FileAction.NEW_FILE, FileAction.NEW_FOLDER, FileAction.RENAME, FileAction.DUPLICATE,
                FileAction.COPY, FileAction.CUT, FileAction.PASTE, FileAction.DELETE, FileAction.DETAILS), a)
    }

    @Test fun fileMenuHasNoCreateOrPaste() {
        val f = ok(ops.createFile(main, "A.java"))
        val a = FileMenu.actions(f, false, true)
        assertFalse(FileAction.NEW_FILE in a || FileAction.NEW_FOLDER in a || FileAction.PASTE in a)
        assertTrue(FileAction.RENAME in a && FileAction.DELETE in a)
    }

    @Test fun rootMenuCannotRenameOrDelete() {
        val a = FileMenu.actions(root, true, true)
        assertTrue(FileAction.NEW_FILE in a && FileAction.PASTE in a)
        assertFalse(FileAction.DELETE in a || FileAction.RENAME in a || FileAction.CUT in a)
    }

    @Test fun duplicateNameIsRejectedAndContentKept() {
        val f = ok(ops.createFile(main, "A.java")); f.writeText("keep")
        assertTrue(err(ops.createFile(main, "A.java")).contains("already exists"))
        assertTrue(ops.createFolder(main, "A.java") is Op.Err)
        assertEquals("keep", f.readText())
        // Same name in a different folder is fine.
        assertTrue(ops.createFile(root, "A.java") is Op.Ok)
    }

    @Test fun invalidNamesAreRejected() {
        for (bad in listOf("", "   ", ".", "..", "a/b", "a\\b", " lead", "trail ", "x\u0000y", "a".repeat(300))) {
            assertTrue("'$bad' should be rejected", ops.createFile(main, bad) is Op.Err)
            assertTrue(ops.createFolder(main, bad) is Op.Err)
        }
        assertEquals(0, main.listFiles()!!.size)
    }

    @Test fun pathTraversalIsBlocked() {
        val outside = tmp.newFolder("outside")
        assertTrue(ops.createFile(main, "../../../../escape.txt") is Op.Err)
        assertTrue(ops.createFile(File(root, "../outside"), "x.txt") is Op.Err)
        assertTrue(ops.createFolder(outside, "x") is Op.Err)
        assertFalse(File(outside, "x.txt").exists())
        assertFalse(File(tmp.root, "escape.txt").exists())
    }

    @Test fun destinationChoicesListRootAndNestedFolders() {
        val labels = FolderChoices.list(root).map { it.label }
        assertEquals("testing/", labels.first())
        assertTrue(labels.containsAll(listOf("app/", "app/src/", "app/src/main/", "app/src/main/java/")))
    }

    @Test fun destinationChoicesSkipBuildAndMetadata() {
        File(root, "build/x").mkdirs(); File(root, ".sketchide").mkdirs(); File(root, ".git").mkdirs()
        val labels = FolderChoices.list(root).map { it.label }
        assertFalse(labels.any { it.startsWith("build") || it.startsWith(".") })
    }

    @Test fun explorerShowsNewFileAfterRefresh() {
        val expanded = setOf(File(root, "app").path, File(root, "app/src").path, File(root, "app/src/main").path, main.path)
        val before = FileListing.flatten(root, expanded, FileSort.NAME).map { it.file.name }
        assertFalse("Main.java" in before)
        ok(ops.createFile(main, "Main.java"))
        val after = FileListing.flatten(root, expanded, FileSort.NAME)
        val row = after.first { it.file.name == "Main.java" }
        assertEquals(4, row.depth)
    }
}
