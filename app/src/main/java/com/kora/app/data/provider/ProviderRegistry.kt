package com.kora.app.data.provider

import android.content.Context
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.provider.MediaProvider

object ProviderRegistry {
    fun getProvider(context: Context, source: MediaSource): MediaProvider {
        return when (source.id) {
            "redtube" -> RedTubeProvider(context, source)
            "xvideos" -> XVideosProvider(context, source)
            "xnxx" -> XNXXProvider(context, source)
            "xhamster" -> XHamsterProvider(context, source)
            "pornhub" -> PornHubProvider(context, source)
            "eporner" -> EpornerProvider(context, source)
            "hqporner" -> HQPornerProvider(context, source)
            "crocotube" -> CrocoTubeProvider(context, source)
            "beeg" -> BeegProvider(context, source)
            "porntrex" -> PorntrexProvider(context, source)
            "pornone" -> PornOneProvider(context, source)
            "tnaflix" -> TnaFlixProvider(context, source)
            "spankbang" -> SpankBangProvider(context, source)
            "chaturbate" -> ChaturbateProvider(context, source)
            "bongacams", "runetki" -> BongaCamsProvider(context, source)
            "stripchat" -> StripchatProvider(context, source)
            else -> GenericSiteProvider(context, source)
        }
    }
}
