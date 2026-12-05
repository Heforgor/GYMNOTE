package com.gymnote.app.transfer

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

internal object ArchiveFiles {
    const val MAX_BYTES = 512L * 1024 * 1024
    const val MAX_ROWS_BYTES = 24L * 1024 * 1024
    private const val MAX_ENTRIES = 8000

    fun copy(input: InputStream, output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(32768)
        var size = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) return size
            size += read
            require(size <= limit) { "파일 크기 제한을 초과했습니다." }
            output.write(buffer, 0, read)
        }
    }

    fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun safeName(name: String): Boolean = name.length in 1..450 &&
        '\\' !in name && ':' !in name && name.none { it.code < 32 } &&
        name.split('/').all { it.isNotBlank() && it != "." && it != ".." }

    fun write(files: Map<String, File>, target: File) {
        require(files.size <= MAX_ENTRIES && files.values.sumOf { it.length() } <= MAX_BYTES)
        ZipOutputStream(target.outputStream().buffered()).use { out ->
            files.forEach { (name, file) ->
                require(safeName(name))
                out.putNextEntry(ZipEntry(name))
                file.inputStream().buffered().use { copy(it, out, MAX_BYTES) }
                out.closeEntry()
            }
        }
        require(target.length() <= MAX_BYTES) { "백업 크기 제한을 초과했습니다." }
    }

    fun extract(archive: File, freshDir: File, allowed: (String) -> Boolean): Map<String, File> {
        require(archive.length() in 1..MAX_BYTES)
        require(freshDir.mkdir())
        val files = linkedMapOf<String, File>()
        var bytes = 0L
        ZipFile(archive).use { zip ->
            require(zip.size() in 1..MAX_ENTRIES)
            for (entry in zip.entries()) {
                val name = entry.name
                require(!entry.isDirectory && safeName(name) && allowed(name) && name !in files) { "지원하지 않는 백업 항목입니다." }
                val limit = minOf(MAX_BYTES - bytes, when {
                    name == "manifest.json" -> 2L * 1024 * 1024
                    name.startsWith("data/") -> MAX_ROWS_BYTES
                    else -> MAX_BYTES
                })
                require(entry.size in 0..limit)
                val file = File(freshDir, name)
                require(file.canonicalPath.startsWith(freshDir.canonicalPath + File.separator))
                file.parentFile?.mkdirs()
                val count = zip.getInputStream(entry).use { input ->
                    file.outputStream().buffered().use { copy(input, it, limit) }
                }
                require(count == entry.size)
                files[name] = file
                bytes += count
            }
        }
        return files
    }
}

internal object Csv {
    fun field(input: String): String {
        val trimmed = input.trimStart()
        val dangerous = trimmed.firstOrNull() in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠') ||
            input.startsWith('\t') || input.startsWith('\r') || input.startsWith('\n')
        val safe = if (dangerous || input.startsWith("'")) "'$input" else input
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
    fun unprotect(input: String): String = if (input.startsWith("'") &&
        field(input.drop(1)) == "\"" + input.replace("\"", "\"\"") + "\"") input.drop(1) else input

    fun header(reader: java.io.Reader): List<String> {
        var header = emptyList<String>()
        read(reader, firstOnly = true) { header = it.map(String::trim) }
        return header
    }

    fun read(reader: java.io.Reader, onRow: (List<String>) -> Unit) = read(reader, firstOnly = false, onRow)

    private fun read(reader: java.io.Reader, firstOnly: Boolean, onRow: (List<String>) -> Unit) {
        val source = java.io.PushbackReader(reader.buffered(), 1)
        val first = source.read()
        if (first >= 0 && first != 0xFEFF) source.unread(first)
        val cells = mutableListOf<String>()
        var cell = StringBuilder()
        var quoted = false
        var endedQuote = false
        var total = 0
        fun flushCell() {
            require(cells.size < 64)
            cells.add(unprotect(cell.toString()))
            cell = StringBuilder()
            endedQuote = false
        }
        fun flushRow() { flushCell(); onRow(cells.toList()); cells.clear() }
        while (true) {
            val n = source.read()
            if (n < 0) break
            require(++total <= 16 * 1024 * 1024 && cell.length < 256 * 1024) { "CSV 크기 제한을 초과했습니다." }
            val ch = n.toChar()
            if (quoted) {
                if (ch == '"') {
                    quoted = false
                    endedQuote = true
                } else cell.append(ch)
            } else when (ch) {
                '"' -> {
                    if (endedQuote) { cell.append('"'); endedQuote = false }
                    else require(cell.isEmpty()) { "CSV 따옴표 형식이 잘못되었습니다." }
                    quoted = true
                }
                ',' -> flushCell()
                '\n', '\r' -> {
                    if (ch == '\r') { val next = source.read(); if (next >= 0 && next != 10) source.unread(next) }
                    flushRow()
                    if (firstOnly) return
                }
                else -> { require(!endedQuote); cell.append(ch) }
            }
        }
        require(!quoted) { "CSV 따옴표가 닫히지 않았습니다." }
        if (cells.isNotEmpty() || cell.isNotEmpty() || endedQuote) flushRow()
    }
}
