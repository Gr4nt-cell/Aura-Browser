package com.gr4nt.aurabrowser.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.gr4nt.aurabrowser.download.core.ByteSink
import com.gr4nt.aurabrowser.download.core.Category
import com.gr4nt.aurabrowser.download.core.FileNames
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** Where a download is written: its final name and a content:// uri or a file path. */
data class Target(val fileName: String, val contentUri: String?, val filePath: String?)

/** A [ByteSink] over a file channel; positional writes from several connections at once are safe. */
class ChannelSink(private val channel: FileChannel, private vararg val owners: Closeable) : ByteSink, Closeable {
    override fun write(position: Long, data: ByteArray, length: Int) {
        val buf = ByteBuffer.wrap(data, 0, length)
        var pos = position
        while (buf.hasRemaining()) pos += channel.write(buf, pos)
    }

    override fun truncate(size: Long) {
        if (channel.size() > size) channel.truncate(size)
    }

    override fun flush() = channel.force(false)

    override fun close() {
        runCatching { channel.close() }
        owners.forEach { runCatching { it.close() } }
    }
}

/**
 * Files downloads into Downloads/Aura Browser/<Category>. Android 10+ uses MediaStore (no storage
 * permission needed); older versions write the file directly when storage permission was given,
 * otherwise into the app's own Downloads folder.
 */
class DownloadStorage(private val context: Context) {

    fun create(name: String, mime: String?, category: Category): Target {
        val type = mime?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileNames.extensionOf(name).orEmpty())
            ?: "application/octet-stream"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Aura Browser/${category.folder}")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Couldn't create the file in Downloads")
            val actual = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: name
            return Target(actual, uri.toString(), null)
        }
        val dir = legacyDir(category).apply { mkdirs() }
        val unique = FileNames.unique(name) { File(dir, it).exists() }
        val file = File(dir, unique)
        file.createNewFile()
        return Target(unique, null, file.absolutePath)
    }

    fun open(e: DownloadEntity): ChannelSink {
        e.contentUri?.let { u ->
            val pfd = context.contentResolver.openFileDescriptor(Uri.parse(u), "rw") ?: throw IOException("The file is gone")
            val out = FileOutputStream(pfd.fileDescriptor)
            return ChannelSink(out.channel, out, pfd)
        }
        val path = e.filePath ?: throw IOException("No file for this download")
        val raf = RandomAccessFile(path, "rw")
        return ChannelSink(raf.channel, raf)
    }

    /** A writable descriptor for MediaMuxer (it needs a fresh, empty file). */
    fun openForMuxer(e: DownloadEntity): android.os.ParcelFileDescriptor {
        e.contentUri?.let { u ->
            return context.contentResolver.openFileDescriptor(Uri.parse(u), "rwt") ?: throw IOException("The file is gone")
        }
        val path = e.filePath ?: throw IOException("No file for this download")
        return android.os.ParcelFileDescriptor.open(
            File(path),
            android.os.ParcelFileDescriptor.MODE_READ_WRITE or android.os.ParcelFileDescriptor.MODE_CREATE or android.os.ParcelFileDescriptor.MODE_TRUNCATE,
        )
    }

    fun size(e: DownloadEntity): Long = runCatching {
        when {
            e.contentUri != null -> context.contentResolver.openFileDescriptor(Uri.parse(e.contentUri), "r")?.use { it.statSize } ?: -1L
            e.filePath != null -> File(e.filePath).length()
            else -> -1L
        }
    }.getOrDefault(-1L)

    /** Makes a finished download visible to other apps. */
    fun publish(e: DownloadEntity) {
        if (e.contentUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            context.contentResolver.update(Uri.parse(e.contentUri), values, null, null)
        } else if (e.filePath != null) {
            MediaScannerConnection.scanFile(context, arrayOf(e.filePath), arrayOf(e.mimeType), null)
        }
    }

    fun delete(e: DownloadEntity) {
        runCatching {
            when {
                e.contentUri != null -> context.contentResolver.delete(Uri.parse(e.contentUri), null, null)
                e.filePath != null -> File(e.filePath).delete()
            }
        }
    }

    fun exists(e: DownloadEntity): Boolean = runCatching {
        when {
            e.contentUri != null -> context.contentResolver.openFileDescriptor(Uri.parse(e.contentUri), "r")?.use { true } ?: false
            e.filePath != null -> File(e.filePath).exists()
            else -> false
        }
    }.getOrDefault(false)

    /** A uri other apps can open (with a read grant). */
    fun shareUri(e: DownloadEntity): Uri? = when {
        e.contentUri != null -> Uri.parse(e.contentUri)
        e.filePath != null -> runCatching { FileProvider.getUriForFile(context, "${context.packageName}.files", File(e.filePath)) }.getOrNull()
        else -> null
    }

    fun sha256(e: DownloadEntity): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = when {
            e.contentUri != null -> context.contentResolver.openInputStream(Uri.parse(e.contentUri))
            e.filePath != null -> File(e.filePath).inputStream()
            else -> null
        } ?: throw IOException("The file is gone")
        input.use { s ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun legacyDir(category: Category): File {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val base = if (granted) {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Aura Browser")
        } else {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(context.filesDir, "downloads")
        }
        return File(base, category.folder)
    }

}
