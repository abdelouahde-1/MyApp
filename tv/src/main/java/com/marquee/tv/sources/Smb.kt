package com.marquee.tv.sources

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.marquee.tv.core.FoundFile
import com.marquee.tv.core.Parser
import com.marquee.tv.core.Source
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/** Network shares (NAS, Windows shared folders) over SMB 2/3. */
object Smb {
    /** Finds a source by id; set by the repository so the player can open smb:// links. */
    @Volatile var sourceLookup: (String) -> Source? = { null }

    private val client by lazy {
        SMBClient(
            SmbConfig.builder()
                .withSecurityProvider(BCSecurityProvider())
                .withTimeout(30, TimeUnit.SECONDS)
                .withSoTimeout(60, TimeUnit.SECONDS)
                .withMultiProtocolNegotiate(true)
                .build(),
        )
    }

    private class Open(val connection: Connection, val session: Session, val share: DiskShare)
    private val open = HashMap<String, Open>()

    private fun key(s: Source) = "${s.host}|${s.share}|${s.user}|${s.domain}|${s.password}"

    /** A connected share, reconnecting if the NAS went to sleep. */
    @Synchronized
    fun share(source: Source): DiskShare {
        val k = key(source)
        open[k]?.let { if (it.connection.isConnected && it.share.isConnected) return it.share }
        open.remove(k)?.let { runCatching { it.connection.close() } }
        val connection = client.connect(source.host!!.trim())
        val auth = if (source.user.isNullOrBlank()) AuthenticationContext.guest()
        else AuthenticationContext(source.user.trim(), source.password.orEmpty().toCharArray(), source.domain?.trim().orEmpty())
        val session = connection.authenticate(auth)
        val share = session.connectShare(source.share!!.trim()) as? DiskShare
            ?: throw IOException("“${source.share}” is not a shared folder")
        open[k] = Open(connection, session, share)
        return share
    }

    private fun smbPath(path: String) = path.trim('/').replace('/', '\\')

    private fun <T> withShare(source: Source, block: (DiskShare) -> T): T = try {
        block(share(source))
    } catch (e: Exception) {
        // One retry with a fresh connection (sleeping NAS, Wi-Fi blip).
        synchronized(this) { open.remove(key(source))?.let { runCatching { it.connection.close() } } }
        block(share(source))
    }

    fun listFolders(source: Source, path: String): List<Folder> = withShare(source) { share ->
        share.list(smbPath(path))
            .filter { isDir(it.fileAttributes) && it.fileName !in setOf(".", "..") && !it.fileName.startsWith(".") && !it.fileName.startsWith("$") }
            .sortedBy { it.fileName.lowercase() }
            .map { Folder(it.fileName, if (path.isBlank()) it.fileName else "${path.trim('/')}/${it.fileName}") }
    }

    private fun isDir(attrs: Long) = EnumWithValue.EnumUtils.isSet(attrs, FileAttributes.FILE_ATTRIBUTE_DIRECTORY)

    fun uriFor(source: Source, sharePath: String): String = "smb://${source.id}/" + Uri.encode(sharePath.trim('/'), "/")

    fun scan(source: Source, onProgress: (String) -> Unit = {}): List<FoundFile> = withShare(source) { share ->
        val out = mutableListOf<FoundFile>()
        val base = source.path.trim('/')
        fun walk(dir: String, depth: Int) {
            if (depth > 10) return
            onProgress(dir.substringAfterLast('/').ifEmpty { source.share.orEmpty() })
            val entries = share.list(smbPath(dir)).filter { it.fileName !in setOf(".", "..") && !it.fileName.startsWith(".") }
            val subtitles = entries.filter { !isDir(it.fileAttributes) && Parser.isSubtitle(it.fileName) }
                .map { it.fileName to uriFor(source, join(dir, it.fileName)) }
            val videosHere = entries.count { !isDir(it.fileAttributes) && Parser.isVideo(it.fileName) }
            for (e in entries.sortedBy { it.fileName }) {
                val full = join(dir, e.fileName)
                if (isDir(e.fileAttributes)) {
                    if (e.fileName.lowercase() !in setOf("\$recycle.bin", "system volume information", "#recycle", "@eadir")) walk(full, depth + 1)
                } else if (Parser.isVideo(e.fileName)) {
                    val rel = if (base.isEmpty()) full else full.removePrefix("$base/")
                    out += FoundFile(source, uriFor(source, full), rel, e.endOfFile, e.lastWriteTime.toEpochMillis(),
                        LocalFiles.matchSubtitles(e.fileName, subtitles, videosHere > 1))
                }
            }
        }
        walk(base, 0)
        out
    }

    private fun join(dir: String, name: String) = if (dir.isEmpty()) name else "$dir/$name"

    /** Checks the address, login and share name; returns an error message or null. */
    fun test(source: Source): String? = try {
        synchronized(this) { open.remove(key(source))?.let { runCatching { it.connection.close() } } }
        share(source).list(smbPath(source.path))
        null
    } catch (e: Exception) {
        friendlyError(e)
    }

    fun friendlyError(e: Throwable): String {
        val msg = generateSequence(e) { it.cause }.mapNotNull { it.message }.joinToString(" / ")
        return when {
            "STATUS_LOGON_FAILURE" in msg -> "Wrong user name or password."
            "STATUS_BAD_NETWORK_NAME" in msg -> "No shared folder with that name on this device."
            "STATUS_ACCESS_DENIED" in msg -> "Access denied: this user can't open that folder."
            "STATUS_OBJECT_NAME_NOT_FOUND" in msg || "STATUS_OBJECT_PATH_NOT_FOUND" in msg -> "That folder doesn't exist on the share."
            e is java.net.UnknownHostException || "UnknownHost" in msg -> "Can't find a device with that name. Try its IP address (like 192.168.1.20)."
            e is java.net.ConnectException || "connect" in msg.lowercase() || "timed out" in msg.lowercase() ->
                "Can't reach the device. Check the address and that it is on the same network."
            else -> msg.ifBlank { e.javaClass.simpleName }
        }
    }

    // ------------------------------------------------------------ streaming into the player

    /** Reads smb:// links for the video player, with a read-ahead buffer to keep network round trips low. */
    @UnstableApi
    class SmbDataSource : BaseDataSource(true) {
        private var file: com.hierynomus.smbj.share.File? = null
        private var uri: Uri? = null
        private var position = 0L
        private var remaining = 0L
        private val buffer = ByteArray(1 shl 20)
        private var bufStart = 0L
        private var bufLen = 0

        override fun open(dataSpec: DataSpec): Long {
            transferInitializing(dataSpec)
            uri = dataSpec.uri
            val source = sourceLookup(dataSpec.uri.host.orEmpty())
                ?: throw DataSourceException(PlaybackError("This network folder was removed"), androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
            val path = dataSpec.uri.path.orEmpty().trim('/')
            try {
                val f = withShare(source) { share ->
                    share.openFile(smbPath(path), EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)
                }
                file = f
                val size = f.fileInformation.standardInformation.endOfFile
                position = dataSpec.position
                remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else size - position
                if (remaining < 0) throw DataSourceException(androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            } catch (e: DataSourceException) {
                throw e
            } catch (e: Exception) {
                throw DataSourceException(PlaybackError(friendlyError(e), e), androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            }
            bufLen = 0
            transferStarted(dataSpec)
            return remaining
        }

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (remaining == 0L) return C.RESULT_END_OF_INPUT
            if (position < bufStart || position >= bufStart + bufLen) {
                val f = file ?: return C.RESULT_END_OF_INPUT
                val n = try {
                    f.read(buffer, position, 0, buffer.size)
                } catch (e: Exception) {
                    throw DataSourceException(PlaybackError(friendlyError(e), e), androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
                }
                if (n <= 0) return C.RESULT_END_OF_INPUT
                bufStart = position
                bufLen = n
            }
            val from = (position - bufStart).toInt()
            val count = minOf(length.toLong(), remaining, (bufLen - from).toLong()).toInt()
            System.arraycopy(buffer, from, target, offset, count)
            position += count
            remaining -= count
            bytesTransferred(count)
            return count
        }

        override fun getUri(): Uri? = uri

        override fun close() {
            uri = null
            runCatching { file?.close() }
            file = null
            transferEnded()
        }
    }

    class PlaybackError(message: String, cause: Throwable? = null) : IOException(message, cause)

    /** Data sources for the player: smb:// goes to the share, everything else (files, content://) to Android. */
    @UnstableApi
    class RoutingDataSourceFactory(private val context: android.content.Context) : DataSource.Factory {
        override fun createDataSource(): DataSource = RoutingDataSource(DefaultDataSource(context, true), SmbDataSource())
    }

    @UnstableApi
    private class RoutingDataSource(private val default: DataSource, private val smb: DataSource) : DataSource {
        private var active: DataSource? = null
        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            default.addTransferListener(transferListener)
            smb.addTransferListener(transferListener)
        }
        override fun open(dataSpec: DataSpec): Long {
            val ds = if (dataSpec.uri.scheme == "smb") smb else default
            active = ds
            return ds.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int) = active!!.read(buffer, offset, length)
        override fun getUri(): Uri? = active?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()
        override fun close() {
            active?.close()
            active = null
        }
    }
}
