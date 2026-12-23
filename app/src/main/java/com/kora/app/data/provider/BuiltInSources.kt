package com.kora.app.data.provider

import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SourceType

object BuiltInSources {
    val videoSources: List<MediaSource> = listOf(
        MediaSource(
            id = "pornhub",
            name = "PornHub",
            shortBadge = "PH",
            baseUrl = "https://www.pornhub.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFFF9000,
            secondaryHex = 0xFF221A0E
        ),
        MediaSource(
            id = "redtube",
            name = "RedTube",
            shortBadge = "RT",
            baseUrl = "https://www.redtube.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFD9232E,
            secondaryHex = 0xFF281014
        ),
        MediaSource(
            id = "xvideos",
            name = "XVideos",
            shortBadge = "XV",
            baseUrl = "https://www.xvideos.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFDE2600,
            secondaryHex = 0xFF26120E
        ),
        MediaSource(
            id = "xhamster",
            name = "xHamster",
            shortBadge = "XH",
            baseUrl = "https://xhamster.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFE34449,
            secondaryHex = 0xFF241317
        ),
        MediaSource(
            id = "xnxx",
            name = "XNXX",
            shortBadge = "XX",
            baseUrl = "https://www.xnxx.com",
            type = SourceType.VIDEO,
            accentHex = 0xFF2E6BE6,
            secondaryHex = 0xFF10192D
        ),
        MediaSource(
            id = "eporner",
            name = "Eporner",
            shortBadge = "EP",
            baseUrl = "https://www.eporner.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFC61616,
            secondaryHex = 0xFF240B0C
        ),
        MediaSource(
            id = "hqporner",
            name = "HQPorner",
            shortBadge = "HQ",
            baseUrl = "https://hqporner.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFFF6E8A,
            secondaryHex = 0xFF26121A
        ),
        MediaSource(
            id = "crocotube",
            name = "CrocoTube",
            shortBadge = "CT",
            baseUrl = "https://crocotube.com",
            type = SourceType.VIDEO,
            accentHex = 0xFF7AC900,
            secondaryHex = 0xFF15240B
        ),
        MediaSource(
            id = "beeg",
            name = "Beeg",
            shortBadge = "BG",
            baseUrl = "https://beeg.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFFF2457,
            secondaryHex = 0xFF230E16
        ),
        MediaSource(
            id = "porntrex",
            name = "Porntrex",
            shortBadge = "PT",
            baseUrl = "https://www.porntrex.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFE84C3D,
            secondaryHex = 0xFF251112
        ),
        MediaSource(
            id = "youporn",
            name = "YouPorn",
            shortBadge = "YP",
            baseUrl = "https://www.youporn.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFEF4B7F,
            secondaryHex = 0xFF251019
        ),
        MediaSource(
            id = "tnaflix",
            name = "TNAFlix",
            shortBadge = "TF",
            baseUrl = "https://www.tnaflix.com",
            type = SourceType.VIDEO,
            accentHex = 0xFFFF8C00,
            secondaryHex = 0xFF24180B
        )
    )

    val liveCamSources: List<MediaSource> = listOf(
        MediaSource(
            id = "chaturbate",
            name = "Chaturbate",
            shortBadge = "CB",
            baseUrl = "https://chaturbate.com",
            type = SourceType.LIVE_CAM,
            accentHex = 0xFFF47D20,
            secondaryHex = 0xFF102029
        ),
        MediaSource(
            id = "runetki",
            name = "Runetki",
            shortBadge = "RN",
            baseUrl = "https://runetki.com",
            type = SourceType.LIVE_CAM,
            accentHex = 0xFFF58A00,
            secondaryHex = 0xFF221A10
        ),
        MediaSource(
            id = "stripchat",
            name = "Stripchat",
            shortBadge = "SC",
            baseUrl = "https://stripchat.com",
            type = SourceType.LIVE_CAM,
            accentHex = 0xFFB83939,
            secondaryHex = 0xFF241012
        ),
        MediaSource(
            id = "bongacams",
            name = "BongaCams",
            shortBadge = "BC",
            baseUrl = "https://bongacams.com",
            type = SourceType.LIVE_CAM,
            accentHex = 0xFFE6194B,
            secondaryHex = 0xFF260E16
        )
    )

    val all: List<MediaSource> = videoSources + liveCamSources
}
