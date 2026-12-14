package com.scrollless.app.domain.android

import com.scrollless.app.data.android.matchesFileQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileCommandParserTest {
    private val parser = DefaultAndroidCommandParser()

    @Test
    fun parsesDownloadsAndPdfSearches() {
        assertEquals(AndroidCommand.FileOperation(FileAction.OPEN_DOWNLOADS), parser.parse("Open my Downloads folder"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.PDF), parser.parse("Find my PDF files"))
        assertEquals(AndroidCommand.FileOperation(FileAction.OPEN_FILE, query = "resume", fileType = FileType.PDF), parser.parse("Open my resume PDF"))
    }

    @Test
    fun parsesNamedRecentAndSourceSearches() {
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, query = "project report"), parser.parse("Find files named project report"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.IMAGE, recentOnly = true), parser.parse("Show my latest screenshots"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.SOURCE), parser.parse("Find my Java programs"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.DOCUMENT, recentOnly = true), parser.parse("Show documents downloaded recently"))
    }

    @Test
    fun fileMatcherIsCaseInsensitivePartialAndTypeAware() {
        val command = AndroidCommand.FileOperation(FileAction.SEARCH, query = "project report", fileType = FileType.PDF)
        assertTrue(matchesFileQuery("Project Report FINAL.PDF", "application/pdf", 100, command, nowEpochSeconds = 100))
        assertFalse(matchesFileQuery("Project Report.txt", "text/plain", 100, command, nowEpochSeconds = 100))
        assertFalse(matchesFileQuery("Other.pdf", "application/pdf", 100, command, nowEpochSeconds = 100))
    }

    @Test
    fun recentMatcherRejectsOldFiles() {
        val command = AndroidCommand.FileOperation(FileAction.SEARCH, recentOnly = true)
        assertTrue(matchesFileQuery("new.pdf", "application/pdf", 100, command, nowEpochSeconds = 100))
        assertFalse(matchesFileQuery("old.pdf", "application/pdf", 100 - 31L * 24L * 60L * 60L, command, nowEpochSeconds = 100))
    }

    @Test
    fun unrelatedShowCommandIsNotTreatedAsFileSearch() {
        assertEquals(null, parser.parse("Show me a joke"))
    }

    @Test
    fun emptyQueryDoesNotMatchUnsupportedFileType() {
        val command = AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.PDF)
        assertFalse(matchesFileQuery("notes.xyz", "application/octet-stream", 100, command, nowEpochSeconds = 100))
    }

    @Test
    fun parsesCommonOfficeExtensionsAndSearchFor() {
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.DOCUMENT), parser.parse("Find DOCX files"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.SPREADSHEET), parser.parse("Find XLSX files"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, fileType = FileType.PRESENTATION), parser.parse("Find PPTX files"))
        assertEquals(AndroidCommand.FileOperation(FileAction.SEARCH, query = "project report"), parser.parse("Search for project report"))
    }

    @Test
    fun applicationLaunchIsNotCapturedByFileCommands() {
        assertEquals(AndroidCommand.OpenApplication("WhatsApp"), parser.parse("Open my WhatsApp"))
    }
}
