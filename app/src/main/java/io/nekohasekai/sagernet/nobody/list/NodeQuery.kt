package io.nekohasekai.sagernet.nobody.list

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import io.nekohasekai.sagernet.nobody.core.NbElector
import io.nekohasekai.sagernet.nobody.core.NbFavs
import io.nekohasekai.sagernet.nobody.core.NbParser
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.NbRegion
import io.nekohasekai.sagernet.nobody.core.NbSourceMap
import io.nekohasekai.sagernet.nobody.core.NbTags

object NodeQuery {

    data class Filter(
        val proto: Int = -1,
        val region: String = "",
        val source: String = "",
        val tag: String = "",
        val query: String = "",
        val mode: Int = NbPrefs.FILTER_ALL,
        val maxPing: Int = 0,
    ) {
        val isEmpty: Boolean
            get() = proto < 0 && region.isBlank() && source.isBlank() && tag.isBlank() &&
                query.isBlank() && mode == NbPrefs.FILTER_ALL && maxPing <= 0
    }

    enum class EmptyReason { NONE, NO_NODES, NO_MATCH }

    fun keyOf(entity: ProxyEntity): String? = runCatching { NbParser.key(entity.requireBean()) }.getOrNull()

    fun sourceOf(entity: ProxyEntity): String {
        val key = keyOf(entity) ?: return ""
        return NbSourceMap.sourceOf(key) ?: ""
    }

    fun apply(all: List<ProxyEntity>, f: Filter): List<ProxyEntity> {
        if (all.isEmpty()) return emptyList()
        return all.filter { entity ->
            if (f.proto >= 0 && entity.type != f.proto) return@filter false
            if (f.region.isNotBlank() && NbRegion.codeOf(entity.displayName()) != f.region) return@filter false
            if (f.source.isNotBlank() && sourceOf(entity) != f.source) return@filter false
            if (f.tag.isNotBlank()) {
                val key = keyOf(entity) ?: return@filter false
                if (!NbTags.tagsOf(key).contains(f.tag)) return@filter false
            }
            if (f.query.isNotBlank() && !entity.displayName().lowercase().contains(f.query)) return@filter false
            when (f.mode) {
                NbPrefs.FILTER_FAV -> if (!NbFavs.isFavorite(entity)) return@filter false
                NbPrefs.FILTER_ALIVE -> if (entity.status != NobodySubscriptions.STATUS_AVAILABLE) return@filter false
                NbPrefs.FILTER_DEAD -> if (entity.status != NobodySubscriptions.STATUS_DEAD) return@filter false
            }
            if (f.maxPing > 0 && entity.ping > 0 && entity.ping > f.maxPing) return@filter false
            true
        }
    }

    fun sort(list: List<ProxyEntity>, mode: Int): List<ProxyEntity> = when (mode) {
        NbPrefs.SORT_NAME -> list.sortedBy { it.displayName().lowercase() }
        NbPrefs.SORT_FAV -> list.sortedWith(
            compareByDescending<ProxyEntity> { NbFavs.isFavorite(it) }
                .thenBy { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
        NbPrefs.SORT_STABLE -> list.sortedWith(
            compareBy<ProxyEntity> { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenByDescending { NbElector.stability(it) }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
        else -> list.sortedWith(
            compareBy<ProxyEntity> { NbFavs.isFavorite(it).not() }
                .thenBy { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
    }

    fun emptyReason(all: Int, shown: Int, f: Filter): EmptyReason = when {
        all <= 0 -> EmptyReason.NO_NODES
        shown <= 0 -> EmptyReason.NO_MATCH
        else -> EmptyReason.NONE
    }
}
