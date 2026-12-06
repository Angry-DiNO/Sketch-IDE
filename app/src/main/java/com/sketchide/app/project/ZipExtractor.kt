package com.sketchide.app.project

import com.sketchide.app.util.Op
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Extracts ZIP archives safely: no path traversal, bounded entry count and total size. */
object ZipExtractor {
    const val MAX_ENTRIES = 50_000
    const val MAX_TOTAL_BYTES = 1L shl 30 // 1 GiB

    fun extract(input: InputStream, dest: File, progress: (String) -> Unit = {}): Op<Int> {
        val destRoot = dest.canonicalFile
        var entries = 0
        var total = 0L
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) return Op.Err("The archive has too many entries.")
                    val out = File(dest, entry.name).canonicalFile
                    if (out != destRoot && !out.path.startsWith(destRoot.path + File.separator)) {
                        return Op.Err("The archive contains an unsafe path (\"${entry.name}\") and was rejected.")
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { o ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = zip.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > MAX_TOTAL_BYTES) return Op.Err("The archive is too large (over 1 GiB unpacked).")
                                o.write(buf, 0, n)
                            }
                        }
                        if (entries % 200 == 0) progress("Extracted $entries files")
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            return Op.Err("Could not read the archive: ${e.message ?: e.javaClass.simpleName}")
        }
        return Op.Ok(entries)
    }
}
