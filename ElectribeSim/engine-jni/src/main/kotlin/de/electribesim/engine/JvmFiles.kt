package de.electribesim.engine

import java.io.File

/** java.io implementation of the shared UI's path-based storage (used by Android and desktop). */
object JvmFiles {
    fun listFiles(dir: String, ext: String?): List<String> =
        File(dir).listFiles { f -> f.isFile && (ext == null || f.extension == ext) }?.map { it.name }?.sorted() ?: emptyList()
    fun readText(path: String): String? = File(path).takeIf { it.isFile }?.readText()
    fun writeText(path: String, text: String) { File(path).also { it.parentFile?.mkdirs() }.writeText(text) }
    fun delete(path: String) { File(path).delete() }
    fun mkdirs(path: String) { File(path).mkdirs() }
}
