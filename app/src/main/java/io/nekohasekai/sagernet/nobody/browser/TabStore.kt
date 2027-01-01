package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

object TabStore {

    const val TAB_HOME = "about:blank#nobody_home"

    const val GROUP_HOME = "auto:home"

    const val GROUP_PINNED = "pin:pinned"

    private const val GROUP_PREFIX = "auto:"

    private const val GROUP_NEW = "group:"

    val COLORS = intArrayOf(
        0xFFE8EAED.toInt(),
        0xFF8AB4F8.toInt(),
        0xFFF28B82.toInt(),
        0xFFFDD663.toInt(),
        0xFF81C995.toInt(),
        0xFFC58AF9.toInt(),
        0xFF78D9EC.toInt(),
        0xFFFF8A65.toInt(),
    )

    fun load(): MutableList<String> {
        val source = if (NbPrivacy.isActive()) BrowserStore.privacyTabList() else BrowserStore.tabs()
        val list = source.toMutableList()
        if (list.isEmpty()) list.add(TAB_HOME)
        return list
    }

    fun activeIndex(size: Int): Int {
        val raw = if (NbPrivacy.isActive()) BrowserStore.privacyActiveTab else BrowserStore.activeTab
        return raw.coerceIn(0, (size - 1).coerceAtLeast(0))
    }

    fun save(tabs: List<String>, active: Int) {
        val index = active.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        if (NbPrivacy.isActive()) {
            BrowserStore.savePrivacyTabs(tabs)
            BrowserStore.privacyActiveTab = index
        } else {
            BrowserStore.saveTabs(tabs)
            BrowserStore.activeTab = index
        }
        prunePinned(tabs)
    }

    fun urlOf(raw: String): String = raw.substringBefore("\t", raw)

    fun titleOf(raw: String): String {
        val parts = raw.split("\t")
        return if (parts.size > 1) parts[1] else ""
    }

    fun groupOf(raw: String): String {
        val parts = raw.split("\t")
        return if (parts.size > 2) parts[2] else ""
    }

    fun encode(url: String, title: String, group: String = ""): String {
        val safeTitle = title.replace("\t", " ")
        if (group.isBlank()) return url + "\t" + safeTitle
        return url + "\t" + safeTitle + "\t" + group.replace("\t", " ")
    }

    fun withGroup(raw: String, group: String): String = encode(urlOf(raw), titleOf(raw), group)

    fun autoGroup(url: String): String {
        if (url.isBlank() || url == TAB_HOME) return GROUP_HOME
        val host = BrowserIcons.host(url).lowercase()
        if (host.isBlank()) return "auto:other"
        return GROUP_PREFIX + host.removePrefix("www.")
    }

    fun effectiveGroup(raw: String): String {
        if (isPinned(raw)) return GROUP_PINNED
        val manual = groupOf(raw)
        if (manual.isNotBlank()) return manual
        return autoGroup(urlOf(raw))
    }

    fun newGroupKey(): String = GROUP_NEW + System.currentTimeMillis().toString(36)

    fun isManualGroup(key: String): Boolean = key.startsWith(GROUP_NEW)

    private fun names(): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        val raw = BrowserStore.tabGroupNames
        if (raw.isBlank()) return map
        for (part in raw.split(";")) {
            if (part.isBlank()) continue
            val index = part.indexOf('=')
            if (index <= 0) continue
            map[part.substring(0, index)] = part.substring(index + 1)
        }
        return map
    }

    fun renameOf(key: String): String = names()[key].orEmpty()

    fun renameGroup(key: String, name: String) {
        val map = names()
        if (name.isBlank()) map.remove(key) else map[key] = name.replace(";", " ").replace("=", " ")
        BrowserStore.tabGroupNames = join(map)
    }

    private fun join(map: LinkedHashMap<String, String>): String {
        val builder = StringBuilder()
        for ((k, v) in map) {
            if (builder.isNotEmpty()) builder.append(';')
            builder.append(k).append('=').append(v)
        }
        return builder.toString()
    }

    private fun colors(): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        val raw = BrowserStore.tabGroupColors
        if (raw.isBlank()) return map
        for (part in raw.split(";")) {
            if (part.isBlank()) continue
            val index = part.indexOf('=')
            if (index <= 0) continue
            map[part.substring(0, index)] = part.substring(index + 1)
        }
        return map
    }

    fun colorOf(key: String): Int {
        val raw = colors()[key] ?: return defaultColor(key)
        return runCatching { android.graphics.Color.parseColor("#" + raw) }.getOrElse { defaultColor(key) }
    }

    private fun defaultColor(key: String): Int {
        if (key == GROUP_HOME) return COLORS[0]
        if (key == GROUP_PINNED) return COLORS[5]
        var sum = 0
        for (c in key) sum = (sum * 31 + c.code) and 0x7FFFFFFF
        return COLORS[sum % COLORS.size]
    }

    fun setColor(key: String, color: Int) {
        val map = colors()
        map[key] = String.format("%06X", 0xFFFFFF and color)
        BrowserStore.tabGroupColors = join(map)
    }

    fun clearColor(key: String) {
        val map = colors()
        map.remove(key)
        BrowserStore.tabGroupColors = join(map)
    }

    fun groupLabel(key: String): String {
        val custom = renameOf(key)
        if (custom.isNotBlank()) return custom
        if (key == GROUP_HOME) return "起始页"
        if (key == GROUP_PINNED) return "已固定"
        if (key.startsWith(GROUP_NEW)) return "新分组"
        if (key.startsWith(GROUP_PREFIX)) return key.removePrefix(GROUP_PREFIX)
        return key
    }

    fun pinnedList(): MutableList<String> =
        BrowserStore.tabPinned.split("\n").filter { it.isNotBlank() }.toMutableList()

    fun isPinned(raw: String): Boolean = pinnedList().contains(urlOf(raw))

    fun setPinned(raw: String, pinned: Boolean) {
        val url = urlOf(raw)
        if (url.isBlank() || url == TAB_HOME) return
        val list = pinnedList()
        if (pinned) {
            if (!list.contains(url)) list.add(0, url)
        } else {
            list.remove(url)
        }
        BrowserStore.tabPinned = list.joinToString("\n")
    }

    private fun prunePinned(tabs: List<String>) {
        val alive = tabs.map { urlOf(it) }.toHashSet()
        val list = pinnedList()
        val keep = list.filter { alive.contains(it) }
        if (keep.size != list.size) BrowserStore.tabPinned = keep.joinToString("\n")
    }

    fun mutedHosts(): MutableSet<String> =
        BrowserStore.mutedHosts.split("\n").filter { it.isNotBlank() }.toHashSet()

    fun isMuted(url: String): Boolean {
        val host = BrowserIcons.host(url).lowercase().removePrefix("www.")
        if (host.isBlank()) return false
        return mutedHosts().contains(host)
    }

    fun setMuted(url: String, muted: Boolean) {
        val host = BrowserIcons.host(url).lowercase().removePrefix("www.")
        if (host.isBlank()) return
        val set = mutedHosts()
        if (muted) set.add(host) else set.remove(host)
        BrowserStore.mutedHosts = set.joinToString("\n")
    }

    fun closeGroup(tabs: MutableList<String>, key: String): Int {
        var count = 0
        val iterator = tabs.iterator()
        while (iterator.hasNext()) {
            val raw = iterator.next()
            if (effectiveGroup(raw) != key) continue
            if (raw != TAB_HOME) {
                BrowserRecent.push(urlOf(raw), titleOf(raw), groupOf(raw))
            }
            iterator.remove()
            count++
        }
        return count
    }

    fun ungroup(tabs: MutableList<String>, key: String): Int {
        var count = 0
        for (index in tabs.indices) {
            val raw = tabs[index]
            if (effectiveGroup(raw) != key) continue
            tabs[index] = encode(urlOf(raw), titleOf(raw), "")
            count++
        }
        return count
    }

    fun moveToGroup(tabs: MutableList<String>, indexes: Collection<Int>, key: String): Int {
        var count = 0
        for (index in indexes) {
            val raw = tabs.getOrNull(index) ?: continue
            tabs[index] = withGroup(raw, key)
            count++
        }
        return count
    }
}