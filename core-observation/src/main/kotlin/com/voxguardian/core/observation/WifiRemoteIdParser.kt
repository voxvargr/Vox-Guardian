/*
 * Copyright (C) 2021 Skydio Inc
 * Copyright (C) 2019 Intel Corporation
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Protocol constants/framing adapted from OpenDroneID receiver-android,
 * commit a2d8e03561fdf94330fed81ebe95366c4388107d:
 * Android/app/src/main/java/org/opendroneid/android/bluetooth/WiFiBeaconScanner.java,
 * OpenDroneIdDataManager.java, OpenDroneIdParser.java and ../Constants.java.
 * This independently implemented Kotlin parser imports no scanning, logging or mapping code.
 */
package com.voxguardian.core.observation

import com.voxguardian.core.model.RemoteIdBasicId
import java.nio.ByteBuffer

/** Data-only IEEE 802.11 vendor-IE parser. A valid frame does not authenticate a drone or prove proximity. */
object WifiRemoteIdParser {
    const val VENDOR_ELEMENT_ID = 221
    const val MAX_IE_CONTENT_BYTES = 255
    const val OBSERVATION_KEY = "wifi.remote-id.vendor-ie"
    private const val MESSAGE_SIZE = 25
    private const val MAX_MESSAGES = 9

    /** Content excludes the IE's element-ID/length bytes, as returned by Android InformationElement.getBytes(). */
    fun parseInformationElement(elementId: Int, content: ByteArray): List<RemoteIdBasicId> {
        if (elementId != VENDOR_ELEMENT_ID || content.size !in 30..MAX_IE_CONTENT_BYTES) return emptyList()
        if ((content[0].toInt() and 255) != 0xfa || (content[1].toInt() and 255) != 0x0b ||
            (content[2].toInt() and 255) != 0xbc || (content[3].toInt() and 255) != 0x0d) return emptyList()
        // OUI[0..2], vendor type[3], sequence counter[4], ODID message[5..].
        val header = content[5].toInt() and 255
        if (header and 15 !in 1..2) return emptyList()
        when (header ushr 4) {
            0 -> if (content.size != 5 + MESSAGE_SIZE) return emptyList()
            15 -> {
                if (content.size < 8 + MESSAGE_SIZE || (content[6].toInt() and 255) != MESSAGE_SIZE) return emptyList()
                val count = content[7].toInt() and 255
                if (count !in 1..MAX_MESSAGES || content.size != 8 + count * MESSAGE_SIZE) return emptyList()
                for (index in 0 until count) {
                    val embedded = content[8 + index * MESSAGE_SIZE].toInt() and 255
                    if (embedded and 15 !in 1..2 || embedded ushr 4 == 15) return emptyList()
                }
            }
            else -> return emptyList() // Only Basic ID or a supported message pack can provide identity evidence.
        }
        // Dropping the three OUI bytes yields the common 0D,counter,message service-data framing.
        return RemoteIdParser.parseServiceData(content.copyOfRange(3, content.size))
            .distinctBy { it.idType to it.identifier }
    }

    /** Reads only remaining bounded bytes and preserves the caller's position, limit and mark. */
    fun parseInformationElement(elementId: Int, content: ByteBuffer): List<RemoteIdBasicId> {
        if (elementId != VENDOR_ELEMENT_ID || content.remaining() !in 30..MAX_IE_CONTENT_BYTES) return emptyList()
        val copy = content.asReadOnlyBuffer()
        val bytes = ByteArray(copy.remaining())
        copy.get(bytes)
        return parseInformationElement(elementId, bytes)
    }
}
