package com.example.engine

import com.example.data.model.DocumentFormat
import com.example.data.model.TextCodeDocModel
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

object TextCodeEngine {

    private const val MAX_TEXT_BYTES = 2 * 1024 * 1024 // 2 MB cap for smooth mobile editing

    fun parse(
        inputStream: InputStream,
        format: DocumentFormat,
        fileName: String
    ): TextCodeDocModel {
        val rawBytes = inputStream.readBytes()
        val truncated = rawBytes.size > MAX_TEXT_BYTES
        val slice = if (truncated) rawBytes.copyOf(MAX_TEXT_BYTES) else rawBytes

        val isBinary = looksLikeBinary(slice)
        if (isBinary) {
            val preview = buildBinarySummary(fileName, rawBytes)
            return TextCodeDocModel(
                content = preview,
                format = format,
                fileName = fileName,
                isBinaryPreview = true
            )
        }

        val text = decodeBestEffort(slice) + if (truncated) "\n\n// [File truncated at 2 MB for preview]" else ""
        return TextCodeDocModel(
            content = text,
            format = format,
            fileName = fileName,
            isBinaryPreview = false
        )
    }

    fun write(model: TextCodeDocModel, outputStream: OutputStream) {
        outputStream.write(model.content.toByteArray(StandardCharsets.UTF_8))
        outputStream.flush()
    }

    private fun looksLikeBinary(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val sampleSize = bytes.size.coerceAtMost(4096)
        var nonPrintable = 0
        var nullCount = 0
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) {
                nullCount++
            } else if (b < 0x09 || (b in 0x0E..0x1F) || b == 0x7F) {
                nonPrintable++
            }
        }
        // Allow UTF-16 BOM
        if (bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))) {
            return false
        }
        return nullCount > 2 || (nonPrintable.toFloat() / sampleSize) > 0.12f
    }

    private fun decodeBestEffort(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun buildBinarySummary(fileName: String, bytes: ByteArray): String {
        val sb = StringBuilder()
        sb.appendLine("Binary File Inspector")
        sb.appendLine("File: $fileName")
        sb.appendLine("Size: ${bytes.size} bytes")
        sb.appendLine()
        sb.appendLine("Hex & ASCII Preview (first 512 bytes):")
        sb.appendLine("----------------------------------------")
        val limit = bytes.size.coerceAtMost(512)
        var offset = 0
        while (offset < limit) {
            sb.append(String.format("%04X  ", offset))
            val ascii = StringBuilder()
            for (i in 0 until 8) {
                if (offset + i < limit) {
                    val v = bytes[offset + i].toInt() and 0xFF
                    sb.append(String.format("%02X ", v))
                    ascii.append(if (v in 32..126) v.toChar() else '.')
                } else {
                    sb.append("   ")
                }
            }
            sb.append(" |").append(ascii).appendLine("|")
            offset += 8
        }
        return sb.toString()
    }
}
