package io.nekohasekai.sagernet.nobody.music

import java.io.File
import java.io.RandomAccessFile

object NbTag {

    data class Tags(val cover: ByteArray?, val lyric: String)

    private const val MAX_READ = 24L * 1024 * 1024

    fun read(path: String): Tags {
        val file = File(path)
        if (!file.isFile) return Tags(null, "")
        return try {
            val head = ByteArray(12)
            RandomAccessFile(file, "r").use { handle ->
                val size = handle.length()
                if (size < 12) return Tags(null, "")
                handle.readFully(head, 0, 12)
                if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                    readId3(handle, size)
                } else if (head[0] == 'f'.code.toByte() && head[1] == 'L'.code.toByte() &&
                    head[2] == 'a'.code.toByte() && head[3] == 'C'.code.toByte()
                ) {
                    readFlac(handle, size)
                } else {
                    Tags(null, "")
                }
            }
        } catch (e: Throwable) {
            Tags(null, "")
        }
    }

    private fun readId3(handle: RandomAccessFile, total: Long): Tags {
        val header = ByteArray(10)
        handle.seek(0)
        handle.readFully(header)
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = syncSafe(header, 6)
        if (tagSize <= 0) return Tags(null, "")
        val limit = minOf(total, 10L + tagSize, MAX_READ)
        val data = ByteArray(limit.toInt() - 10)
        handle.seek(10)
        handle.readFully(data)
        var offset = 0
        if (flags and 0x40 != 0 && data.size > 4) {
            offset = if (major >= 4) syncSafe(data, 0) else beInt(data, 0) + 4
        }
        var cover: ByteArray? = null
        var lyric = ""
        while (offset + 10 <= data.size) {
            val idLength = if (major <= 2) 3 else 4
            val id = String(data, offset, idLength, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val frameSize: Int
            val payloadOffset: Int
            if (major <= 2) {
                frameSize = (data[offset + 3].toInt() and 0xFF shl 16) or
                    (data[offset + 4].toInt() and 0xFF shl 8) or
                    (data[offset + 5].toInt() and 0xFF)
                payloadOffset = offset + 6
            } else if (major >= 4) {
                frameSize = syncSafe(data, offset + 4)
                payloadOffset = offset + 10
            } else {
                frameSize = beInt(data, offset + 4)
                payloadOffset = offset + 10
            }
            if (frameSize <= 0 || payloadOffset + frameSize > data.size) break
            val payload = data.copyOfRange(payloadOffset, payloadOffset + frameSize)
            when (id) {
                "APIC", "PIC" -> if (cover == null) cover = parseApic(payload, major <= 2)
                "USLT", "ULT" -> if (lyric.isBlank()) lyric = parseUslt(payload)
                "SYLT" -> if (lyric.isBlank()) lyric = parseSylt(payload)
            }
            offset = payloadOffset + frameSize
            if (major >= 4) {
                while (offset + 10 <= data.size && data[offset].toInt() == 0) offset++
            }
        }
        return Tags(cover, lyric)
    }

    private fun parseApic(payload: ByteArray, legacy: Boolean): ByteArray? {
        if (payload.size < 4) return null
        val encoding = payload[0].toInt() and 0xFF
        var index = 1
        index = if (legacy) {
            index + 3
        } else {
            val end = indexOfZero(payload, index)
            if (end < 0) return null
            end + 1
        }
        if (index >= payload.size) return null
        index += 1
        val stop = if (encoding == 1 || encoding == 2) {
            indexOfDoubleZero(payload, index)
        } else {
            indexOfZero(payload, index)
        }
        index = if (stop < 0) payload.size else stop + if (encoding == 1 || encoding == 2) 2 else 1
        if (index >= payload.size) return null
        return payload.copyOfRange(index, payload.size)
    }

    private fun parseUslt(payload: ByteArray): String {
        if (payload.size < 5) return ""
        val encoding = payload[0].toInt() and 0xFF
        var index = 4
        val stop = if (encoding == 1 || encoding == 2) {
            indexOfDoubleZero(payload, index)
        } else {
            indexOfZero(payload, index)
        }
        index = if (stop < 0) 4 else stop + if (encoding == 1 || encoding == 2) 2 else 1
        if (index >= payload.size) return ""
        return decode(payload, index, payload.size, encoding)
    }

    private fun parseSylt(payload: ByteArray): String {
        if (payload.size < 7) return ""
        val encoding = payload[0].toInt() and 0xFF
        var index = 6
        val builder = StringBuilder()
        while (index < payload.size) {
            val stop = if (encoding == 1 || encoding == 2) {
                indexOfDoubleZero(payload, index)
            } else {
                indexOfZero(payload, index)
            }
            if (stop < 0 || stop + 1 + (if (encoding == 1 || encoding == 2) 2 else 1) + 4 > payload.size) break
            val text = decode(payload, index, stop, encoding)
            val timeIndex = stop + (if (encoding == 1 || encoding == 2) 2 else 1)
            val ms = beInt(payload, timeIndex)
            builder.append("[").append(timeStamp(ms)).append("]").append(text).append("\n")
            index = timeIndex + 5
        }
        return builder.toString()
    }

    private fun timeStamp(ms: Int): String {
        val safe = if (ms < 0) 0 else ms
        val minute = safe / 60000
        val second = (safe % 60000) / 1000
        val milli = safe % 1000
        return String.format("%02d:%02d.%03d", minute, second, milli)
    }

    private fun readFlac(handle: RandomAccessFile, total: Long): Tags {
        var offset = 4L
        var cover: ByteArray? = null
        var lyric = ""
        val header = ByteArray(4)
        while (offset + 4 <= total && offset < MAX_READ) {
            handle.seek(offset)
            handle.readFully(header)
            val last = header[0].toInt() and 0x80 != 0
            val type = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)
            offset += 4
            if (length > 0 && length < 8 * 1024 * 1024) {
                val payload = ByteArray(length)
                handle.seek(offset)
                handle.readFully(payload)
                if (type == 4 && lyric.isBlank()) lyric = parseVorbis(payload)
                if (type == 6 && cover == null) cover = parseFlacPicture(payload)
            }
            offset += length
            if (last) break
        }
        return Tags(cover, lyric)
    }

    private fun parseVorbis(payload: ByteArray): String {
        var index = 0
        if (payload.size < 8) return ""
        val vendorLength = leInt(payload, 0)
        index = 4 + vendorLength
        if (index + 4 > payload.size) return ""
        val count = leInt(payload, index)
        index += 4
        var found = ""
        for (step in 0 until count) {
            if (index + 4 > payload.size) break
            val length = leInt(payload, index)
            index += 4
            if (length <= 0 || index + length > payload.size) break
            val pair = String(payload, index, length, Charsets.UTF_8)
            index += length
            val key = pair.substringBefore('=').uppercase()
            if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYNCEDLYRICS") {
                val value = pair.substringAfter('=', "")
                if (value.isNotBlank()) found = value
            }
        }
        return found
    }

    private fun parseFlacPicture(payload: ByteArray): ByteArray? {
        var index = 0
        if (payload.size < 8) return null
        index += 4
        if (index + 4 > payload.size) return null
        val mimeLength = beInt(payload, index)
        index += 4 + mimeLength
        if (index + 4 > payload.size) return null
        val descLength = beInt(payload, index)
        index += 4 + descLength
        index += 16
        if (index + 4 > payload.size) return null
        val dataLength = beInt(payload, index)
        index += 4
        if (dataLength <= 0 || index + dataLength > payload.size) return null
        return payload.copyOfRange(index, index + dataLength)
    }

    private fun decode(bytes: ByteArray, from: Int, to: Int, encoding: Int): String {
        if (to <= from) return ""
        return try {
            when (encoding) {
                1 -> String(bytes, from, to - from, Charsets.UTF_16)
                2 -> String(bytes, from, to - from, Charsets.UTF_16BE)
                3 -> String(bytes, from, to - from, Charsets.UTF_8)
                else -> String(bytes, from, to - from, Charsets.ISO_8859_1)
            }.replace("\u0000", "").trim()
        } catch (e: Throwable) {
            ""
        }
    }

    private fun indexOfZero(data: ByteArray, from: Int): Int {
        var index = from
        while (index < data.size) {
            if (data[index].toInt() == 0) return index
            index++
        }
        return -1
    }

    private fun indexOfDoubleZero(data: ByteArray, from: Int): Int {
        var index = from
        while (index + 1 < data.size) {
            if (data[index].toInt() == 0 && data[index + 1].toInt() == 0) return index
            index += 2
        }
        return -1
    }

    private fun syncSafe(data: ByteArray, from: Int): Int {
        if (from + 4 > data.size) return 0
        return ((data[from].toInt() and 0x7F) shl 21) or
            ((data[from + 1].toInt() and 0x7F) shl 14) or
            ((data[from + 2].toInt() and 0x7F) shl 7) or
            (data[from + 3].toInt() and 0x7F)
    }

    private fun beInt(data: ByteArray, from: Int): Int {
        if (from + 4 > data.size) return 0
        return ((data[from].toInt() and 0xFF) shl 24) or
            ((data[from + 1].toInt() and 0xFF) shl 16) or
            ((data[from + 2].toInt() and 0xFF) shl 8) or
            (data[from + 3].toInt() and 0xFF)
    }

    private fun leInt(data: ByteArray, from: Int): Int {
        if (from + 4 > data.size) return 0
        return (data[from].toInt() and 0xFF) or
            ((data[from + 1].toInt() and 0xFF) shl 8) or
            ((data[from + 2].toInt() and 0xFF) shl 16) or
            ((data[from + 3].toInt() and 0xFF) shl 24)
    }
}
