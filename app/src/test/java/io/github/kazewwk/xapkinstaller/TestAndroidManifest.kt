package io.github.kazewwk.xapkinstaller

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Small binary XML fixture used to distinguish APK identities inside synthetic archives. */
internal fun androidManifest(attributes: Map<String, String>): ByteArray {
    val strings = linkedMapOf<String, Int>()
    fun index(value: String) = strings.getOrPut(value) { strings.size }
    val namespace = index("http://schemas.android.com/apk/res/android")
    val nodes = ByteArrayOutputStream()
    fun element(name: String, attributes: Map<String, String>) {
        val nameId = index(name)
        val header = buffer(36 + 20 * attributes.size)
        header.putShort(0x0102).putShort(16).putInt(header.capacity()).putInt(0).putInt(-1)
        header.putInt(-1).putInt(nameId).putShort(20).putShort(20).putShort(attributes.size.toShort())
        header.putShort(0).putShort(0).putShort(0)
        attributes.forEach { (key, value) ->
            val ns = if (key.startsWith("android:")) namespace else -1
            val valueId = index(value)
            header.putInt(ns).putInt(index(key.substringAfter(':'))).putInt(valueId)
            header.putShort(8).put(0).put(3).putInt(valueId)
        }
        nodes.write(header.array())
    }
    fun end(name: String) {
        nodes.write(buffer(24).putShort(0x0103).putShort(16).putInt(24).putInt(0).putInt(-1)
            .putInt(-1).putInt(index(name)).array())
    }
    element("manifest", attributes)
    element("uses-sdk", mapOf("android:minSdkVersion" to "24", "android:targetSdkVersion" to "34"))
    end("uses-sdk")
    end("manifest")

    val stringData = ByteArrayOutputStream()
    val offsets = strings.keys.map { text ->
        val offset = stringData.size()
        val encoded = text.toByteArray(Charsets.UTF_8)
        require(text.length < 128 && encoded.size < 128)
        stringData.write(text.length)
        stringData.write(encoded.size)
        stringData.write(encoded)
        stringData.write(0)
        offset
    }
    while (stringData.size() % 4 != 0) stringData.write(0)
    val poolOffset = 28 + 4 * offsets.size
    val pool = buffer(poolOffset + stringData.size())
    pool.putShort(1).putShort(28).putInt(pool.capacity()).putInt(strings.size).putInt(0)
        .putInt(0x100).putInt(poolOffset).putInt(0)
    offsets.forEach(pool::putInt)
    pool.put(stringData.toByteArray())
    val xml = buffer(8 + pool.capacity() + nodes.size())
    return xml.putShort(3).putShort(8).putInt(xml.capacity()).put(pool.array()).put(nodes.toByteArray()).array()
}

private fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
