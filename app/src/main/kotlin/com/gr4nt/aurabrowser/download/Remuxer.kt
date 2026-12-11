package com.gr4nt.aurabrowser.download

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Presents downloaded segment files (init first) as one continuous file, without copying them. */
class SegmentFilesSource(private val files: List<File>) : MediaDataSource() {
    private val starts = LongArray(files.size)
    private val total: Long
    private var openIndex = -1
    private var open: RandomAccessFile? = null

    init {
        var pos = 0L
        files.forEachIndexed { i, f ->
            starts[i] = pos
            pos += f.length()
        }
        total = pos
    }

    override fun getSize(): Long = total

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= total) return -1
        var idx = starts.binarySearch(position).let { if (it >= 0) it else -it - 2 }
        var pos = position
        var written = 0
        while (written < size && idx < files.size) {
            val raf = fileAt(idx)
            val local = pos - starts[idx]
            val len = files[idx].length()
            if (local >= len) {
                idx++
                continue
            }
            raf.seek(local)
            val n = raf.read(buffer, offset + written, minOf((size - written).toLong(), len - local).toInt())
            if (n <= 0) break
            written += n
            pos += n
        }
        return if (written == 0) -1 else written
    }

    private fun fileAt(i: Int): RandomAccessFile {
        if (i != openIndex) {
            open?.close()
            open = RandomAccessFile(files[i], "r")
            openIndex = i
        }
        return open!!
    }

    @Synchronized
    override fun close() {
        open?.close()
        open = null
        openIndex = -1
    }
}

/**
 * Copies audio and video samples from downloaded segments into one MP4 (or WebM) file with
 * MediaExtractor and MediaMuxer. Nothing is re-encoded, so it is fast and lossless; separate audio
 * and video tracks (DASH, HLS alternate audio) are merged into the same file.
 */
object Remuxer {
    class Input(val source: MediaDataSource, val takeVideo: Boolean, val takeAudio: Boolean)

    fun remux(inputs: List<Input>, output: FileDescriptor, webm: Boolean, onProgress: (Float) -> Unit) {
        val extractors = ArrayList<Pair<MediaExtractor, Map<Int, Int>>>()
        val muxer = MediaMuxer(output, if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            var durationUs = 0L
            var maxInput = 1 shl 20
            for (input in inputs) {
                val ex = MediaExtractor()
                ex.setDataSource(input.source)
                val map = HashMap<Int, Int>()
                var gotVideo = false
                var gotAudio = false
                for (t in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(t)
                    val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                    val want = (mime.startsWith("video/") && input.takeVideo && !gotVideo) || (mime.startsWith("audio/") && input.takeAudio && !gotAudio)
                    if (!want) continue
                    val track = try {
                        muxer.addTrack(f)
                    } catch (e: Exception) {
                        throw IOException("This video's format ($mime) can't be saved as ${if (webm) "WebM" else "MP4"}", e)
                    }
                    ex.selectTrack(t)
                    map[t] = track
                    if (mime.startsWith("video/")) gotVideo = true else gotAudio = true
                    if (f.containsKey(MediaFormat.KEY_DURATION)) durationUs = maxOf(durationUs, f.getLong(MediaFormat.KEY_DURATION))
                    if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxInput = maxOf(maxInput, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                if (map.isEmpty()) ex.release() else extractors += ex to map
            }
            if (extractors.isEmpty()) throw IOException("No audio or video found in the stream")
            val base = extractors.minOf { (ex, _) -> ex.sampleTime.takeIf { it >= 0 } ?: Long.MAX_VALUE }.let { if (it == Long.MAX_VALUE) 0 else it }
            muxer.start()
            started = true
            val buffer = ByteBuffer.allocateDirect(maxOf(maxInput, 4 shl 20))
            val info = MediaCodec.BufferInfo()
            var lastReport = 0L
            while (true) {
                // Interleave: always take the input whose next sample is earliest.
                val next = extractors.filter { it.first.sampleTime >= 0 }.minByOrNull { it.first.sampleTime } ?: break
                val (ex, map) = next
                val track = map[ex.sampleTrackIndex]
                if (track != null) {
                    buffer.clear()
                    val size = ex.readSampleData(buffer, 0)
                    if (size >= 0) {
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = (ex.sampleTime - base).coerceAtLeast(0)
                        info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                        muxer.writeSampleData(track, buffer, info)
                        if (durationUs > 0 && info.presentationTimeUs - lastReport > 1_000_000) {
                            lastReport = info.presentationTimeUs
                            onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                        }
                    }
                }
                ex.advance()
                if (Thread.interrupted()) throw InterruptedException()
            }
            onProgress(1f)
        } finally {
            extractors.forEach { runCatching { it.first.release() } }
            runCatching { if (started) muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}
