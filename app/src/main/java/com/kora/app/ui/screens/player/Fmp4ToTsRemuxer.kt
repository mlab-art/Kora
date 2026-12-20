package com.kora.app.ui.screens.player

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Pure-Kotlin, zero-dependency fMP4 (ISO BMFF init.mp4 + .m4s) -> MPEG-TS (188-byte packets)
 * live remuxer. Zero CPU video transcoding — simply repacks H.264 (AVCC -> Annex-B + SPS/PPS)
 * and AAC (raw -> ADTS) into standard ISO/IEC 13818-1 MPEG-TS (video/mp2t) that ALL old and
 * new Smart TVs (LG webOS, Samsung Tizen/Orsay, Sony, Philips) play natively over DLNA!
 */
class Fmp4ToTsRemuxer {

    private data class TrackInfo(
        val trackId: Int,
        val isVideo: Boolean,
        val timescale: Long,
        var defaultDuration: Long = 0L,
        var defaultSize: Int = 0,
        var nalLengthSize: Int = 4,
        val spsList: MutableList<ByteArray> = mutableListOf(),
        val ppsList: MutableList<ByteArray> = mutableListOf(),
        var aacProfile: Int = 2,      // AAC-LC
        var aacFreqIdx: Int = 4,      // 44100 Hz default
        var aacChannels: Int = 2      // Stereo default
    )

    private data class MediaSample(
        val isVideo: Boolean,
        val dts90k: Long,
        val pts90k: Long,
        val data: ByteArray,
        val isKeyFrame: Boolean
    )

    private val tracks = LinkedHashMap<Int, TrackInfo>()
    private val audioTracks = LinkedHashMap<Int, TrackInfo>()
    private var videoCc = 0
    private var audioCc = 0
    private var patCc = 0
    private var pmtCc = 0
    private var baseDts90k: Long? = null

    private var hasVideoTrack = false
    private var hasAudioTrack = false

    val isInitialized: Boolean get() = hasVideoTrack || hasAudioTrack

    fun initFromMp4(initBytes: ByteArray): Boolean {
        tracks.clear()
        audioTracks.clear()
        hasVideoTrack = false
        hasAudioTrack = false
        parseContainerBoxes(initBytes, 0, initBytes.size, tracks)
        hasVideoTrack = tracks.values.any { it.isVideo && it.spsList.isNotEmpty() }
        hasAudioTrack = tracks.values.any { !it.isVideo }
        return isInitialized
    }

    /**
     * Initializes a separate audio init.mp4 (used by LL-HLS streams like Chaturbate where
     * #EXT-X-MEDIA:TYPE=AUDIO points to its own fMP4 playlist).
     */
    fun initAudioFromMp4(audioInitBytes: ByteArray): Boolean {
        audioTracks.clear()
        parseContainerBoxes(audioInitBytes, 0, audioInitBytes.size, audioTracks)
        val found = audioTracks.values.any { !it.isVideo }
        if (found) hasAudioTrack = true
        return found
    }

    /**
     * Remuxes a single .m4s fragment (or a paired video + separate audio .m4s fragment) into
     * standard 188-byte MPEG-TS packets written directly to [out]. Returns total TS bytes written.
     */
    fun remuxFragment(fragmentBytes: ByteArray, out: OutputStream, audioFragmentBytes: ByteArray? = null): Int {
        if (!isInitialized || fragmentBytes.size < 16) return 0
        val samples = mutableListOf<MediaSample>()
        extractFragmentSamples(fragmentBytes, tracks, samples)
        if (audioFragmentBytes != null && audioFragmentBytes.size >= 16 && audioTracks.isNotEmpty()) {
            extractFragmentSamples(audioFragmentBytes, audioTracks, samples)
        }
        if (samples.isEmpty()) return 0

        samples.sortBy { it.dts90k }

        val buf = ByteArrayOutputStream(fragmentBytes.size + (audioFragmentBytes?.size ?: 0) + 8192)
        // Emit PAT + PMT at the start of every fragment so Smart TVs lock on instantly
        writePat(buf)
        writePmt(buf)

        val videoTrack = tracks.values.firstOrNull { it.isVideo }
        val audioTrack = audioTracks.values.firstOrNull { !it.isVideo } ?: tracks.values.firstOrNull { !it.isVideo }

        for (sample in samples) {
            val base = baseDts90k ?: sample.dts90k.also { baseDts90k = it }
            val normDts = ((sample.dts90k - base) + 9000L).coerceAtLeast(0L)
            val normPts = ((sample.pts90k - base) + 9000L).coerceAtLeast(normDts)

            if (sample.isVideo && hasVideoTrack && videoTrack != null) {
                val annexB = convertAvccToAnnexB(sample.data, videoTrack, sample.isKeyFrame)
                if (annexB.isNotEmpty()) {
                    writePesAsTs(
                        out = buf,
                        pid = PID_VIDEO,
                        streamId = 0xE0,
                        payload = annexB,
                        pts90k = normPts,
                        dts90k = if (normPts != normDts) normDts else -1L,
                        includePcr = true,
                        pcr90k = normDts,
                        isVideo = true
                    )
                }
            } else if (!sample.isVideo && hasAudioTrack && audioTrack != null) {
                val adtsFrame = wrapAacWithAdts(sample.data, audioTrack)
                writePesAsTs(
                    out = buf,
                    pid = PID_AUDIO,
                    streamId = 0xC0,
                    payload = adtsFrame,
                    pts90k = normPts,
                    dts90k = -1L,
                    includePcr = false,
                    pcr90k = 0L,
                    isVideo = false
                )
            }
        }

        val tsBytes = buf.toByteArray()
        if (tsBytes.isNotEmpty()) {
            out.write(tsBytes)
        }
        return tsBytes.size
    }

    // ==================== ISO BMFF (init.mp4) Parsing ====================

    private fun parseContainerBoxes(data: ByteArray, start: Int, end: Int, targetTracks: MutableMap<Int, TrackInfo>) {
        var pos = start
        while (pos + 8 <= end) {
            val box = readBoxHeader(data, pos, end) ?: break
            when (box.type) {
                "moov", "mvex" -> parseContainerBoxes(data, box.payloadStart, box.boxEnd, targetTracks)
                "trak" -> parseTrak(data, box.payloadStart, box.boxEnd, targetTracks)
                "trex" -> parseTrex(data, box.payloadStart, box.boxEnd, targetTracks)
            }
            pos = box.boxEnd
        }
    }

    private fun parseTrak(data: ByteArray, start: Int, end: Int, targetTracks: MutableMap<Int, TrackInfo>) {
        var trackId = -1
        var timescale = 90000L
        var isVideo: Boolean? = null
        var nalLenSize = 4
        val spsList = mutableListOf<ByteArray>()
        val ppsList = mutableListOf<ByteArray>()
        var aacProfile = 2
        var aacFreqIdx = 4
        var aacChannels = 2

        fun walk(s: Int, e: Int) {
            var pos = s
            while (pos + 8 <= e) {
                val box = readBoxHeader(data, pos, e) ?: break
                val p = box.payloadStart
                when (box.type) {
                    "tkhd" -> {
                        if (p + 24 <= box.boxEnd) {
                            val ver = data[p].toInt() and 0xFF
                            trackId = if (ver == 1 && p + 24 <= box.boxEnd) readInt32(data, p + 20) else readInt32(data, p + 12)
                        }
                    }
                    "mdia", "minf", "stbl" -> walk(p, box.boxEnd)
                    "mdhd" -> {
                        if (p + 24 <= box.boxEnd) {
                            val ver = data[p].toInt() and 0xFF
                            val ts = if (ver == 1 && p + 24 <= box.boxEnd) readUInt32(data, p + 20) else readUInt32(data, p + 12)
                            if (ts > 0) timescale = ts
                        }
                    }
                    "hdlr" -> {
                        if (p + 12 <= box.boxEnd) {
                            val handler = String(data, p + 8, 4, Charsets.ISO_8859_1)
                            if (handler == "vide") isVideo = true
                            else if (handler == "soun") isVideo = false
                        }
                    }
                    "stsd" -> {
                        // version(1)+flags(3)+entryCount(4) = 8 bytes
                        if (p + 16 <= box.boxEnd) {
                            var entryPos = p + 8
                            while (entryPos + 8 <= box.boxEnd) {
                                val entry = readBoxHeader(data, entryPos, box.boxEnd) ?: break
                                when (entry.type) {
                                    "avc1", "avc3", "encv" -> {
                                        isVideo = true
                                        // VisualSampleEntry has 78 bytes of fixed header before child boxes
                                        val childStart = entry.payloadStart + 78
                                        if (childStart < entry.boxEnd) {
                                            findChildBox(data, childStart, entry.boxEnd, "avcC")?.let { avcc ->
                                                parseAvcC(data, avcc.payloadStart, avcc.boxEnd, spsList, ppsList)?.let {
                                                    nalLenSize = it
                                                }
                                            }
                                        }
                                    }
                                    "mp4a", "enca" -> {
                                        isVideo = false
                                        // AudioSampleEntry has 28 bytes of fixed header before child boxes
                                        val childStart = entry.payloadStart + 28
                                        if (childStart < entry.boxEnd) {
                                            findChildBox(data, childStart, entry.boxEnd, "esds")?.let { esds ->
                                                parseEsdsAudioConfig(data, esds.payloadStart, esds.boxEnd)?.let { (prof, freq, ch) ->
                                                    aacProfile = prof
                                                    aacFreqIdx = freq
                                                    aacChannels = ch
                                                }
                                            }
                                        }
                                    }
                                }
                                entryPos = entry.boxEnd
                            }
                        }
                    }
                }
                pos = box.boxEnd
            }
        }

        walk(start, end)
        val vidFlag = isVideo ?: return
        if (trackId <= 0) return
        val existing = targetTracks[trackId]
        val info = TrackInfo(
            trackId = trackId,
            isVideo = vidFlag,
            timescale = timescale,
            defaultDuration = existing?.defaultDuration ?: 0L,
            defaultSize = existing?.defaultSize ?: 0,
            nalLengthSize = nalLenSize,
            spsList = spsList,
            ppsList = ppsList,
            aacProfile = aacProfile,
            aacFreqIdx = aacFreqIdx,
            aacChannels = aacChannels
        )
        targetTracks[trackId] = info
    }

    private fun parseTrex(data: ByteArray, start: Int, end: Int, targetTracks: MutableMap<Int, TrackInfo>) {
        // version(1)+flags(3)+trackId(4)+defaultSampleDescIdx(4)+defaultSampleDuration(4)+defaultSampleSize(4)
        if (start + 20 > end) return
        val trackId = readInt32(data, start + 4)
        val defDur = readUInt32(data, start + 12)
        val defSize = readInt32(data, start + 16)
        targetTracks[trackId]?.let {
            it.defaultDuration = defDur
            it.defaultSize = defSize
        }
    }

    private fun parseAvcC(
        data: ByteArray,
        start: Int,
        end: Int,
        spsOut: MutableList<ByteArray>,
        ppsOut: MutableList<ByteArray>
    ): Int? {
        if (start + 7 > end) return null
        val nalLenSize = (data[start + 4].toInt() and 0x03) + 1
        var pos = start + 5
        val numSps = data[pos++].toInt() and 0x1F
        repeat(numSps) {
            if (pos + 2 > end) return nalLenSize
            val len = readUInt16(data, pos)
            pos += 2
            if (pos + len <= end && len > 0) {
                spsOut.add(data.copyOfRange(pos, pos + len))
            }
            pos += len
        }
        if (pos >= end) return nalLenSize
        val numPps = data[pos++].toInt() and 0xFF
        repeat(numPps) {
            if (pos + 2 > end) return nalLenSize
            val len = readUInt16(data, pos)
            pos += 2
            if (pos + len <= end && len > 0) {
                ppsOut.add(data.copyOfRange(pos, pos + len))
            }
            pos += len
        }
        return nalLenSize
    }

    private fun parseEsdsAudioConfig(data: ByteArray, start: Int, end: Int): Triple<Int, Int, Int>? {
        // Scan for DecoderSpecificInfo descriptor tag 0x05 inside esds box
        var pos = start + 4
        while (pos + 4 < end) {
            if ((data[pos].toInt() and 0xFF) == 0x05) {
                pos++
                // Read expandable descriptor length (up to 4 bytes with high bit continuation)
                var size = 0
                var lenBytes = 0
                while (pos < end && lenBytes < 4) {
                    val b = data[pos++].toInt() and 0xFF
                    size = (size shl 7) or (b and 0x7F)
                    lenBytes++
                    if ((b and 0x80) == 0) break
                }
                if (size >= 2 && pos + 2 <= end) {
                    val b0 = data[pos].toInt() and 0xFF
                    val b1 = data[pos + 1].toInt() and 0xFF
                    val audioObjectType = (b0 ushr 3) and 0x1F
                    val freqIdx = ((b0 and 0x07) shl 1) or ((b1 ushr 7) and 0x01)
                    val channels = (b1 ushr 3) and 0x0F
                    if (audioObjectType in 1..4 && freqIdx in 0..12 && channels in 1..7) {
                        return Triple(audioObjectType, freqIdx, channels)
                    }
                }
            }
            pos++
        }
        return null
    }

    // ==================== Fragment (.m4s moof + mdat) Parsing ====================

    private fun extractFragmentSamples(
        data: ByteArray,
        trackMap: Map<Int, TrackInfo>,
        outSamples: MutableList<MediaSample>
    ) {
        var pos = 0
        val end = data.size
        while (pos + 8 <= end) {
            val box = readBoxHeader(data, pos, end) ?: break
            if (box.type == "moof") {
                parseMoof(data, box.boxStart, box.payloadStart, box.boxEnd, trackMap, outSamples)
            }
            pos = box.boxEnd
        }
    }

    private fun parseMoof(
        data: ByteArray,
        moofStart: Int,
        start: Int,
        end: Int,
        trackMap: Map<Int, TrackInfo>,
        outSamples: MutableList<MediaSample>
    ) {
        var pos = start
        while (pos + 8 <= end) {
            val box = readBoxHeader(data, pos, end) ?: break
            if (box.type == "traf") {
                parseTraf(data, moofStart, box.payloadStart, box.boxEnd, trackMap, outSamples)
            }
            pos = box.boxEnd
        }
    }

    private fun parseTraf(
        data: ByteArray,
        moofStart: Int,
        start: Int,
        end: Int,
        trackMap: Map<Int, TrackInfo>,
        outSamples: MutableList<MediaSample>
    ) {
        var trackId = -1
        var baseDataOffset = moofStart.toLong()
        var defDuration = -1L
        var defSize = -1
        var baseDecodeTime = 0L

        val truns = mutableListOf<BoxHeader>()
        var pos = start
        while (pos + 8 <= end) {
            val box = readBoxHeader(data, pos, end) ?: break
            val p = box.payloadStart
            when (box.type) {
                "tfhd" -> {
                    if (p + 8 <= box.boxEnd) {
                        val flags = readUInt24(data, p + 1)
                        trackId = readInt32(data, p + 4)
                        var off = p + 8
                        if ((flags and 0x000001) != 0 && off + 8 <= box.boxEnd) {
                            baseDataOffset = readInt64(data, off)
                            off += 8
                        }
                        if ((flags and 0x000002) != 0) off += 4 // sample_description_index
                        if ((flags and 0x000008) != 0 && off + 4 <= box.boxEnd) {
                            defDuration = readUInt32(data, off)
                            off += 4
                        }
                        if ((flags and 0x000010) != 0 && off + 4 <= box.boxEnd) {
                            defSize = readInt32(data, off)
                        }
                    }
                }
                "tfdt" -> {
                    if (p + 8 <= box.boxEnd) {
                        val ver = data[p].toInt() and 0xFF
                        baseDecodeTime = if (ver == 1 && p + 12 <= box.boxEnd) {
                            readInt64(data, p + 4)
                        } else {
                            readUInt32(data, p + 4)
                        }
                    }
                }
                "trun" -> truns.add(box)
            }
            pos = box.boxEnd
        }

        val track = trackMap[trackId] ?: return
        val effDefDur = if (defDuration >= 0) defDuration else track.defaultDuration
        val effDefSize = if (defSize >= 0) defSize else track.defaultSize
        var runningTime = baseDecodeTime

        for (trun in truns) {
            val p = trun.payloadStart
            if (p + 8 > trun.boxEnd) continue
            val ver = data[p].toInt() and 0xFF
            val flags = readUInt24(data, p + 1)
            val sampleCount = readInt32(data, p + 4)
            var off = p + 8

            var dataCursor = baseDataOffset.toInt()
            if ((flags and 0x000001) != 0 && off + 4 <= trun.boxEnd) {
                dataCursor += readInt32(data, off)
                off += 4
            }
            var firstSampleFlags = -1
            if ((flags and 0x000004) != 0 && off + 4 <= trun.boxEnd) {
                firstSampleFlags = readInt32(data, off)
                off += 4
            }

            val hasDur = (flags and 0x000100) != 0
            val hasSize = (flags and 0x000200) != 0
            val hasFlags = (flags and 0x000400) != 0
            val hasCts = (flags and 0x000800) != 0

            for (i in 0 until sampleCount) {
                val sDur = if (hasDur && off + 4 <= trun.boxEnd) {
                    readUInt32(data, off).also { off += 4 }
                } else effDefDur
                val sSize = if (hasSize && off + 4 <= trun.boxEnd) {
                    readInt32(data, off).also { off += 4 }
                } else effDefSize
                val sFlags = if (hasFlags && off + 4 <= trun.boxEnd) {
                    readInt32(data, off).also { off += 4 }
                } else if (i == 0 && firstSampleFlags >= 0) firstSampleFlags else 0
                val ctsOffset = if (hasCts && off + 4 <= trun.boxEnd) {
                    val rawCts = readInt32(data, off).also { off += 4 }
                    if (ver == 0) (rawCts.toLong() and 0xFFFFFFFFL) else rawCts.toLong()
                } else 0L

                if (sSize > 0 && dataCursor >= 0 && dataCursor + sSize <= data.size) {
                    val sampleBytes = data.copyOfRange(dataCursor, dataCursor + sSize)
                    val dts90k = (runningTime * 90_000L) / track.timescale
                    val pts90k = ((runningTime + ctsOffset) * 90_000L) / track.timescale
                    val isKey = track.isVideo && ((i == 0 && firstSampleFlags >= 0 && ((sFlags ushr 16) and 0x01) == 0) ||
                        containsIdrNalu(sampleBytes, track.nalLengthSize))
                    outSamples.add(
                        MediaSample(
                            isVideo = track.isVideo,
                            dts90k = dts90k,
                            pts90k = pts90k,
                            data = sampleBytes,
                            isKeyFrame = isKey
                        )
                    )
                }
                dataCursor += sSize.coerceAtLeast(0)
                runningTime += sDur
            }
        }
    }

    // ==================== H.264 Annex-B & AAC ADTS Conversion ====================

    private fun containsIdrNalu(sample: ByteArray, nalLenSize: Int): Boolean {
        var pos = 0
        while (pos + nalLenSize < sample.size) {
            val len = readVarInt(sample, pos, nalLenSize)
            pos += nalLenSize
            if (len <= 0 || pos + len > sample.size) break
            val nalType = sample[pos].toInt() and 0x1F
            if (nalType == 5) return true
            pos += len
        }
        return false
    }

    private fun convertAvccToAnnexB(sample: ByteArray, track: TrackInfo, isKeyFrame: Boolean): ByteArray {
        val out = ByteArrayOutputStream(sample.size + 128)
        // Access Unit Delimiter (AUD) helps LG/Samsung hardware H.264 decoders frame cleanly
        out.write(ANNEX_B_AUD)

        var wroteSpsPps = false
        var pos = 0
        while (pos + track.nalLengthSize <= sample.size) {
            val len = readVarInt(sample, pos, track.nalLengthSize)
            pos += track.nalLengthSize
            if (len <= 0 || pos + len > sample.size) break
            val nalType = sample[pos].toInt() and 0x1F
            if (nalType == 9) {
                // Skip duplicate AUD
                pos += len
                continue
            }
            if ((nalType == 5 || isKeyFrame) && !wroteSpsPps) {
                track.spsList.forEach { sps ->
                    out.write(START_CODE_4)
                    out.write(sps)
                }
                track.ppsList.forEach { pps ->
                    out.write(START_CODE_4)
                    out.write(pps)
                }
                wroteSpsPps = true
            }
            out.write(START_CODE_4)
            out.write(sample, pos, len)
            pos += len
        }
        return out.toByteArray()
    }

    private fun wrapAacWithAdts(aacFrame: ByteArray, track: TrackInfo): ByteArray {
        val frameLen = aacFrame.size + 7
        val profileMinus1 = (track.aacProfile - 1).coerceIn(0, 3)
        val freqIdx = track.aacFreqIdx.coerceIn(0, 12)
        val channels = track.aacChannels.coerceIn(1, 7)

        val out = ByteArray(frameLen)
        out[0] = 0xFF.toByte()
        out[1] = 0xF1.toByte() // MPEG-4, Layer 0, no CRC
        out[2] = ((profileMinus1 shl 6) or (freqIdx shl 2) or (channels ushr 2)).toByte()
        out[3] = (((channels and 0x03) shl 6) or ((frameLen ushr 11) and 0x03)).toByte()
        out[4] = ((frameLen ushr 3) and 0xFF).toByte()
        out[5] = (((frameLen and 0x07) shl 5) or 0x1F).toByte()
        out[6] = 0xFC.toByte()
        System.arraycopy(aacFrame, 0, out, 7, aacFrame.size)
        return out
    }

    // ==================== MPEG-TS Packetizer (188-byte packets) ====================

    private fun writePat(out: ByteArrayOutputStream) {
        val section = byteArrayOf(
            0x00,                   // table_id = PAT
            0xB0.toByte(), 0x0D,    // section_syntax_indicator + length = 13
            0x00, 0x01,             // transport_stream_id = 1
            0xC1.toByte(),          // version 0, current_next = 1
            0x00, 0x00,             // section_number = 0, last_section_number = 0
            0x00, 0x01,             // program_number = 1
            (0xE0 or ((PID_PMT ushr 8) and 0x1F)).toByte(),
            (PID_PMT and 0xFF).toByte()
        )
        writePsiPacket(out, PID_PAT, section, patCc)
        patCc = (patCc + 1) and 0x0F
    }

    private fun writePmt(out: ByteArrayOutputStream) {
        val streamsBuf = ByteArrayOutputStream()
        if (hasVideoTrack) {
            streamsBuf.write(0x1B) // H.264 / AVC
            streamsBuf.write(0xE0 or ((PID_VIDEO ushr 8) and 0x1F))
            streamsBuf.write(PID_VIDEO and 0xFF)
            streamsBuf.write(0xF0)
            streamsBuf.write(0x00)
        }
        if (hasAudioTrack) {
            streamsBuf.write(0x0F) // AAC ADTS
            streamsBuf.write(0xE0 or ((PID_AUDIO ushr 8) and 0x1F))
            streamsBuf.write(PID_AUDIO and 0xFF)
            streamsBuf.write(0xF0)
            streamsBuf.write(0x00)
        }
        val esBytes = streamsBuf.toByteArray()
        val pcrPid = if (hasVideoTrack) PID_VIDEO else PID_AUDIO
        val secLen = 9 + esBytes.size + 4 // header after length + ES info + CRC32
        val section = ByteArray(3 + secLen - 4)
        section[0] = 0x02 // table_id = PMT
        section[1] = (0xB0 or ((secLen ushr 8) and 0x0F)).toByte()
        section[2] = (secLen and 0xFF).toByte()
        section[3] = 0x00
        section[4] = 0x01 // program_number = 1
        section[5] = 0xC1.toByte()
        section[6] = 0x00
        section[7] = 0x00
        section[8] = (0xE0 or ((pcrPid ushr 8) and 0x1F)).toByte()
        section[9] = (pcrPid and 0xFF).toByte()
        section[10] = 0xF0.toByte()
        section[11] = 0x00
        System.arraycopy(esBytes, 0, section, 12, esBytes.size)

        writePsiPacket(out, PID_PMT, section, pmtCc)
        pmtCc = (pmtCc + 1) and 0x0F
    }

    private fun writePsiPacket(out: ByteArrayOutputStream, pid: Int, sectionNoCrc: ByteArray, cc: Int) {
        val pkt = ByteArray(188) { 0xFF.toByte() }
        pkt[0] = 0x47
        pkt[1] = (0x40 or ((pid ushr 8) and 0x1F)).toByte()
        pkt[2] = (pid and 0xFF).toByte()
        pkt[3] = (0x10 or (cc and 0x0F)).toByte()
        pkt[4] = 0x00 // pointer_field
        System.arraycopy(sectionNoCrc, 0, pkt, 5, sectionNoCrc.size)
        val crc = mpegCrc32(sectionNoCrc)
        val crcPos = 5 + sectionNoCrc.size
        pkt[crcPos] = ((crc ushr 24) and 0xFF).toByte()
        pkt[crcPos + 1] = ((crc ushr 16) and 0xFF).toByte()
        pkt[crcPos + 2] = ((crc ushr 8) and 0xFF).toByte()
        pkt[crcPos + 3] = (crc and 0xFF).toByte()
        out.write(pkt)
    }

    private fun writePesAsTs(
        out: ByteArrayOutputStream,
        pid: Int,
        streamId: Int,
        payload: ByteArray,
        pts90k: Long,
        dts90k: Long,
        includePcr: Boolean,
        pcr90k: Long,
        isVideo: Boolean
    ) {
        val hasDts = dts90k >= 0L
        val optHdrLen = if (hasDts) 10 else 5
        val pesHeaderLen = 9 + optHdrLen
        val pesTotalLen = 3 + optHdrLen + payload.size
        val pesLenField = if (isVideo && pesTotalLen > 0xFFFF) 0 else pesTotalLen.coerceAtMost(0xFFFF)

        val pes = ByteArray(pesHeaderLen + payload.size)
        pes[0] = 0x00
        pes[1] = 0x00
        pes[2] = 0x01
        pes[3] = streamId.toByte()
        pes[4] = ((pesLenField ushr 8) and 0xFF).toByte()
        pes[5] = (pesLenField and 0xFF).toByte()
        pes[6] = 0x80.toByte()
        pes[7] = (if (hasDts) 0xC0 else 0x80).toByte()
        pes[8] = optHdrLen.toByte()
        writeTimestamp(pes, 9, if (hasDts) 0x30 else 0x20, pts90k)
        if (hasDts) {
            writeTimestamp(pes, 14, 0x10, dts90k)
        }
        System.arraycopy(payload, 0, pes, pesHeaderLen, payload.size)

        var offset = 0
        var first = true
        while (offset < pes.size) {
            val pkt = ByteArray(188) { 0xFF.toByte() }
            val cc = if (isVideo) {
                videoCc.also { videoCc = (videoCc + 1) and 0x0F }
            } else {
                audioCc.also { audioCc = (audioCc + 1) and 0x0F }
            }
            val remaining = pes.size - offset
            val needPcr = first && includePcr
            val minAdaptBytes = if (needPcr) 8 else 0 // 1 len + 1 flags + 6 PCR

            val maxPayload = 184 - minAdaptBytes
            val chunkSize = minOf(remaining, maxPayload)
            val stuffing = 184 - chunkSize

            pkt[0] = 0x47
            pkt[1] = ((if (first) 0x40 else 0x00) or ((pid ushr 8) and 0x1F)).toByte()
            pkt[2] = (pid and 0xFF).toByte()

            var cursor = 4
            if (stuffing > 0) {
                pkt[3] = (0x30 or (cc and 0x0F)).toByte() // adaptation + payload
                val adaptLen = stuffing - 1
                pkt[cursor++] = adaptLen.toByte()
                if (adaptLen > 0) {
                    if (needPcr) {
                        pkt[cursor++] = 0x10 // PCR flag
                        val pcrBase = pcr90k and 0x1FFFFFFFFL
                        pkt[cursor++] = ((pcrBase ushr 25) and 0xFF).toByte()
                        pkt[cursor++] = ((pcrBase ushr 17) and 0xFF).toByte()
                        pkt[cursor++] = ((pcrBase ushr 9) and 0xFF).toByte()
                        pkt[cursor++] = ((pcrBase ushr 1) and 0xFF).toByte()
                        pkt[cursor++] = (((pcrBase and 0x01) shl 7) or 0x7E).toByte()
                        pkt[cursor++] = 0x00
                    } else {
                        pkt[cursor++] = 0x00 // no flags, just stuffing 0xFF
                    }
                    cursor = 4 + stuffing
                }
            } else {
                pkt[3] = (0x10 or (cc and 0x0F)).toByte() // payload only
            }

            System.arraycopy(pes, offset, pkt, cursor, chunkSize)
            out.write(pkt)
            offset += chunkSize
            first = false
        }
    }

    private fun writeTimestamp(buf: ByteArray, offset: Int, prefix: Int, ts90k: Long) {
        val t = ts90k and 0x1FFFFFFFFL
        buf[offset] = (prefix or (((t ushr 29) and 0x0E).toInt()) or 0x01).toByte()
        buf[offset + 1] = ((t ushr 22) and 0xFF).toByte()
        buf[offset + 2] = ((((t ushr 14) and 0xFE).toInt()) or 0x01).toByte()
        buf[offset + 3] = ((t ushr 7) and 0xFF).toByte()
        buf[offset + 4] = ((((t shl 1) and 0xFE).toInt()) or 0x01).toByte()
    }

    private fun mpegCrc32(data: ByteArray): Int {
        var crc = 0xFFFFFFFF.toInt()
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 24)
            repeat(8) {
                crc = if ((crc and 0x80000000.toInt()) != 0) {
                    (crc shl 1) xor 0x04C11DB7
                } else {
                    crc shl 1
                }
            }
        }
        return crc
    }

    // ==================== Binary Helpers ====================

    private data class BoxHeader(
        val type: String,
        val boxStart: Int,
        val payloadStart: Int,
        val boxEnd: Int
    )

    private fun readBoxHeader(data: ByteArray, pos: Int, limit: Int): BoxHeader? {
        if (pos + 8 > limit) return null
        val size32 = readUInt32(data, pos)
        val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
        val (headerLen, boxSize) = when (size32) {
            0L -> 8 to (limit - pos).toLong()
            1L -> {
                if (pos + 16 > limit) return null
                16 to readInt64(data, pos + 8)
            }
            else -> 8 to size32
        }
        if (boxSize < headerLen) return null
        val boxEnd = (pos + boxSize).coerceAtMost(limit.toLong()).toInt()
        return BoxHeader(type, pos, pos + headerLen, boxEnd)
    }

    private fun findChildBox(data: ByteArray, start: Int, end: Int, targetType: String): BoxHeader? {
        var pos = start
        while (pos + 8 <= end) {
            val box = readBoxHeader(data, pos, end) ?: break
            if (box.type == targetType) return box
            pos = box.boxEnd
        }
        return null
    }

    private fun readUInt16(d: ByteArray, o: Int): Int =
        ((d[o].toInt() and 0xFF) shl 8) or (d[o + 1].toInt() and 0xFF)

    private fun readUInt24(d: ByteArray, o: Int): Int =
        ((d[o].toInt() and 0xFF) shl 16) or ((d[o + 1].toInt() and 0xFF) shl 8) or (d[o + 2].toInt() and 0xFF)

    private fun readInt32(d: ByteArray, o: Int): Int =
        ((d[o].toInt() and 0xFF) shl 24) or ((d[o + 1].toInt() and 0xFF) shl 16) or
            ((d[o + 2].toInt() and 0xFF) shl 8) or (d[o + 3].toInt() and 0xFF)

    private fun readUInt32(d: ByteArray, o: Int): Long = readInt32(d, o).toLong() and 0xFFFFFFFFL

    private fun readInt64(d: ByteArray, o: Int): Long =
        (readUInt32(d, o) shl 32) or readUInt32(d, o + 4)

    private fun readVarInt(d: ByteArray, o: Int, len: Int): Int {
        var v = 0
        for (i in 0 until len) {
            v = (v shl 8) or (d[o + i].toInt() and 0xFF)
        }
        return v
    }

    companion object {
        private const val PID_PAT = 0x0000
        private const val PID_PMT = 0x1000
        private const val PID_VIDEO = 0x0100
        private const val PID_AUDIO = 0x0101
        private val START_CODE_4 = byteArrayOf(0x00, 0x00, 0x00, 0x01)
        private val ANNEX_B_AUD = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x09, 0xF0.toByte())
    }
}
