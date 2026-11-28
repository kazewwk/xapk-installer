package io.github.kazewwk.xapkinstaller.core.archive

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

internal data class ApkManifestFallback(
    val packageName: String,
    val minSdk: Int,
    val targetSdk: Int,
    val versionCode: Long,
    val versionName: String?,
    val label: String?,
) {
    companion object {
        private const val MANIFEST_LIMIT = 2 * 1024 * 1024

        // PackageManager can refuse even to describe an APK whose minimum SDK is too high.
        // Read its small binary XML manifest only for that compatibility check.
        fun read(apk: File): ApkManifestFallback? = runCatching {
            ZipFile(apk).use { zip ->
                val entry = zip.getEntry("AndroidManifest.xml") ?: return null
                if (entry.size !in 8..MANIFEST_LIMIT.toLong()) return null
                val bytes = zip.getInputStream(entry).use { stream ->
                    val result = ByteArray(entry.size.toInt())
                    java.io.DataInputStream(stream).readFully(result)
                    result
                }
                parse(bytes)
            }
        }.getOrNull()

        internal fun parse(bytes: ByteArray): ApkManifestFallback? {
            val xml = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (xml.u16(0) != 0x0003) return null
            val end = xml.getInt(4)
            if (end !in 8..bytes.size) return null
            var position = xml.u16(2)
            var strings: StringPool? = null
            var manifest = emptyMap<String, String>()
            var sdk = emptyMap<String, String>()
            var app = emptyMap<String, String>()

            while (position in 8..end - 8) {
                val headerSize = xml.u16(position + 2)
                val size = xml.getInt(position + 4)
                if (headerSize < 8 || size !in headerSize..end - position) return null
                when (xml.u16(position)) {
                    0x0001 -> strings = StringPool(xml, position, headerSize, size)
                    0x0102 -> {
                        val pool = strings ?: return null
                        val element = position + headerSize
                        when (pool[xml.getInt(element + 4)]) {
                            "manifest" -> manifest = attributes(xml, element, pool)
                            "uses-sdk" -> sdk = attributes(xml, element, pool)
                            "application" -> app = attributes(xml, element, pool)
                        }
                    }
                }
                position += size
            }
            val pkg = manifest["package"] ?: return null
            val minSdk = sdk["minSdkVersion"]?.toIntOrNull() ?: return null
            val target = sdk["targetSdkVersion"]?.toIntOrNull() ?: minSdk
            val code = manifest["versionCode"]?.toLongOrNull() ?: 0
            val major = manifest["versionCodeMajor"]?.toLongOrNull() ?: 0
            return ApkManifestFallback(pkg, minSdk, target, (major shl 32) or code, manifest["versionName"], app["label"])
        }

        private fun attributes(xml: ByteBuffer, element: Int, strings: StringPool): Map<String, String> {
            val start = element + xml.u16(element + 8)
            val stride = xml.u16(element + 10)
            val count = xml.u16(element + 12)
            if (stride < 20 || count > (xml.limit() - start) / stride) return emptyMap()
            return buildMap {
                for (index in 0 until count) {
                    val attr = start + index * stride
                    val name = strings[xml.getInt(attr + 4)] ?: continue
                    val type = xml.get(attr + 15).toInt() and 0xff
                    val value = xml.getInt(attr + 16)
                    when (type) {
                        0x03 -> strings[value]?.let { put(name, it) }
                        0x10, 0x11 -> put(name, value.toUInt().toString())
                    }
                }
            }
        }
    }

    private class StringPool(
        private val xml: ByteBuffer,
        private val start: Int,
        private val header: Int,
        size: Int,
    ) {
        private val end = start + size
        private val count = xml.getInt(start + 8)
        private val utf8 = xml.getInt(start + 16) and 0x100 != 0
        private val data = start + xml.getInt(start + 20)

        init {
            require(header >= 28 && count in 0..(size - header) / 4 && data in start + header..end)
        }

        operator fun get(index: Int): String? {
            if (index !in 0 until count) return null
            val position = data + xml.getInt(start + header + index * 4)
            if (position !in data until end) return null
            val (offset, byteCount) = if (utf8) {
                val lengthOffset = position + if (xml.get(position).toInt() and 0x80 != 0) 2 else 1
                val first = xml.get(lengthOffset).toInt() and 0xff
                if (first and 0x80 == 0) lengthOffset + 1 to first
                else lengthOffset + 2 to (((first and 0x7f) shl 8) or (xml.get(lengthOffset + 1).toInt() and 0xff))
            } else {
                val first = xml.u16(position)
                if (first and 0x8000 == 0) position + 2 to first * 2
                else position + 4 to ((((first and 0x7fff) shl 16) or xml.u16(position + 2)) * 2)
            }
            if (offset !in position..end || byteCount !in 0..end - offset) return null
            return String(xml.array(), offset, byteCount, if (utf8) Charsets.UTF_8 else Charsets.UTF_16LE)
        }
    }
}

private fun ByteBuffer.u16(offset: Int): Int = getShort(offset).toInt() and 0xffff
