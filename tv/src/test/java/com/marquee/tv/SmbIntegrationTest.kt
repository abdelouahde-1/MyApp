package com.marquee.tv

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.marquee.tv.core.ItemType
import com.marquee.tv.core.Library
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.core.LibraryType
import com.marquee.tv.core.Source
import com.marquee.tv.core.SourceKind
import com.marquee.tv.sources.Smb
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/**
 * Talks to a real SMB server. Runs only when one is configured:
 * SMB_TEST_HOST, SMB_TEST_SHARE, SMB_TEST_USER, SMB_TEST_PASSWORD, and SMB_TEST_LOCAL_DIR (the shared folder on this machine).
 * The share must hold the library made by media-library/test/fixtures/make-library.js.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
@UnstableApi
class SmbIntegrationTest {
    private val host = System.getenv("SMB_TEST_HOST")
    private val localDir = System.getenv("SMB_TEST_LOCAL_DIR")

    private fun source(path: String = "", type: LibraryType = LibraryType.AUTO, password: String? = System.getenv("SMB_TEST_PASSWORD"), share: String? = System.getenv("SMB_TEST_SHARE")) =
        Source("nas", SourceKind.SMB, type, path, "NAS", host = host, share = share, user = System.getenv("SMB_TEST_USER"), password = password)

    @Before fun needsServer() {
        assumeTrue("No SMB test server configured", !host.isNullOrBlank())
    }

    @Test fun explainsLoginProblems() {
        assertNull(Smb.test(source()))
        assertEquals("Wrong user name or password.", Smb.test(source(password = "wrong")))
        assertEquals("No shared folder with that name on this device.", Smb.test(source(share = "nope")))
        assertEquals("That folder doesn't exist on the share.", Smb.test(source(path = "Nope")))
    }

    @Test fun browsesAndScansAShare() {
        assertEquals(listOf("Downloads", "Movies", "Series"), Smb.listFolders(source(), "").map { it.name })
        assertEquals(listOf("Breaking Bad", "Night Shift Diaries"), Smb.listFolders(source(), "Series").map { it.name })

        val series = source("Series", LibraryType.SERIES)
        val movies = source("Movies", LibraryType.MOVIES).copy(id = "nas2")
        val found = Smb.scan(series) + Smb.scan(movies)
        val lib = LibraryLogic.build(found, Library())
        assertEquals(
            listOf("Breaking Bad", "Home Video", "Inception", "Kill Bill Vol 1", "Night Shift Diaries", "Parasite", "The Matrix"),
            lib.items.map { it.title }.sorted(),
        )
        val bb = lib.items.first { it.title == "Breaking Bad" && it.type == ItemType.SHOW }
        assertEquals(8, bb.episodes.size)
        val matrix = lib.files.values.first { it.relPath.startsWith("The Matrix") && !it.relPath.contains("Sample") }
        assertEquals("English", matrix.subtitles.single().label)
        assertTrue(matrix.uri.startsWith("smb://nas2/Movies/The%20Matrix%20(1999)/"))
    }

    @Test fun streamsBytesToThePlayer() {
        val movies = source("Movies", LibraryType.MOVIES)
        Smb.sourceLookup = { if (it == movies.id) movies else null }
        val file = Smb.scan(movies).first { it.relPath.endsWith("Inception.2010.720p.mkv") }
        val local = File(localDir, "Movies/Inception.2010.720p.mkv")

        val ds = Smb.SmbDataSource()
        val start = 123_457L
        val length = ds.open(DataSpec.Builder().setUri(Uri.parse(file.uri)).setPosition(start).build())
        assertEquals(local.length() - start, length)
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(7_000) // odd size: exercises the read-ahead buffer edges
        while (true) {
            val n = ds.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        ds.close()
        val expected = ByteArray((local.length() - start).toInt())
        RandomAccessFile(local, "r").use { it.seek(start); it.readFully(expected) }
        assertArrayEquals(expected, out.toByteArray())

        // Subtitles are read the same way.
        val srt = Smb.scan(movies).first { it.relPath.contains("Matrix") && it.subtitles.isNotEmpty() }.subtitles.single()
        val sds = Smb.SmbDataSource()
        sds.open(DataSpec(Uri.parse(srt.uri)))
        val sb = ByteArray(4096)
        val n = sds.read(sb, 0, sb.size)
        sds.close()
        assertTrue(String(sb, 0, n).contains("Wake up, Neo"))
    }
}
