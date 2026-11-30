package com.duckbuk.app.webrtc

object SdpUtils {

    fun capOpusBitrate(sdp: String, maxAverageBitrateBps: Int = 24_000): String {
        val lineSeparator = if (sdp.contains("\r\n")) "\r\n" else "\n"
        val lines = sdp.split(lineSeparator).toMutableList()

        val opusRegex = Regex("^a=rtpmap:(\\d+) opus/48000(/\\d+)?$", RegexOption.IGNORE_CASE)
        var opusPayloadType: String? = null
        var opusRtpmapIndex = -1

        for (i in lines.indices) {
            val match = opusRegex.find(lines[i].trim())
            if (match != null) {
                opusPayloadType = match.groupValues[1]
                opusRtpmapIndex = i
                break
            }
        }

        if (opusPayloadType == null) return sdp

        val fmtpPrefix = "a=fmtp:$opusPayloadType "
        val fmtpIndex = lines.indexOfFirst { it.trim().startsWith(fmtpPrefix) }

        if (fmtpIndex >= 0) {
            val existing = lines[fmtpIndex].trim()
            val updated = if (existing.contains("maxaveragebitrate=")) {
                existing.replace(
                    Regex("maxaveragebitrate=\\d+"),
                    "maxaveragebitrate=$maxAverageBitrateBps"
                )
            } else {
                "$existing;maxaveragebitrate=$maxAverageBitrateBps"
            }
            lines[fmtpIndex] = updated
        } else if (opusRtpmapIndex >= 0) {
            lines.add(
                opusRtpmapIndex + 1,
                "a=fmtp:$opusPayloadType minptime=10;useinbandfec=1;maxaveragebitrate=$maxAverageBitrateBps"
            )
        }

        return lines.joinToString(lineSeparator)
    }
}
