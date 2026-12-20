package com.kora.app.domain.provider

import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaCategory
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.StreamOption

/**
 * Unified contract implemented by every built-in site provider and by GenericSiteProvider
 * for user-added sites.
 */
interface MediaProvider {
    val source: MediaSource

    /** Orientations genuinely supported by this site (override for sites that only have Straight, etc.). */
    val supportedOrientations: List<ContentOrientation>
        get() = ContentOrientation.entries

    /** Per-site display label for an orientation (e.g. HQPorner maps GAY slot to "Бисексуалы"). */
    fun orientationLabel(orientation: ContentOrientation): String = orientation.label

    suspend fun getCategories(): List<MediaCategory>

    suspend fun getItems(
        category: MediaCategory? = null,
        sort: SortOrder = SortOrder.DEFAULT,
        orientation: ContentOrientation = ContentOrientation.STRAIGHT,
        page: Int = 1
    ): List<MediaItem>

    suspend fun search(
        query: String,
        orientation: ContentOrientation = ContentOrientation.STRAIGHT,
        page: Int = 1
    ): List<MediaItem>

    suspend fun resolveStreams(item: MediaItem): List<StreamOption>
}
