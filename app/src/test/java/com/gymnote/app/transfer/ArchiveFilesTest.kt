package com.gymnote.app.transfer

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ArchiveFilesTest {
    @Test fun koreanCsvEscapesAndRoundTrips() {
        val input = listOf("벤치,프레스", "첫 줄\n둘째 \"줄\"", "=SUM(1,2)", "\t+수식", "'원본", "")
        val csv = input.joinToString(",") { Csv.field(it) }
        assertTrue(csv.contains("'=SUM"))
        val actual = mutableListOf<List<String>>()
        Csv.read((csv + "\r\n").reader(), actual::add)
        assertEquals(listOf(input), actual)
    }

    @Test fun rejectedArchivesCannotEscapeAndTruncatedZipFails() {
        val dir = Files.createTempDirectory("gym-test").toFile()
        try {
            val bad = dir.resolve("unsafe.zip")
            ZipOutputStream(bad.outputStream()).use {
                it.putNextEntry(ZipEntry("../escape")); it.write(42); it.closeEntry()
            }
            assertTrue(runCatching { ArchiveFiles.extract(bad, dir.resolve("staging")) { true } }.isFailure)
            assertFalse(dir.resolve("escape").exists())
            bad.writeBytes(bad.readBytes().dropLast(22).toByteArray())
            assertTrue(runCatching { ArchiveFiles.extract(bad, dir.resolve("truncated")) { true } }.isFailure)
        } finally { dir.deleteRecursively() }
    }

    @Test fun boundedCopyAndRoundTrip() {
        val dir = Files.createTempDirectory("gym-test").toFile()
        try {
            val source = dir.resolve("sample").apply { writeText("한글과 사진") }
            val archive = dir.resolve("backup.zip")
            ArchiveFiles.write(mapOf("attachments/sample" to source), archive)
            val imported = ArchiveFiles.extract(archive, dir.resolve("incoming")) { it.startsWith("attachments/") }
            assertEquals(ArchiveFiles.hash(source), ArchiveFiles.hash(imported.getValue("attachments/sample")))
            assertTrue(runCatching { ArchiveFiles.copy(source.inputStream(), ByteArrayOutputStream(), 2) }.isFailure)
        } finally { dir.deleteRecursively() }
    }
}
