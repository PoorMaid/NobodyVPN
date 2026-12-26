package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity

class UrlTest(
    private val timeout: Int = 5000,
    private val linkOverride: String? = null,
) {

    val link = linkOverride?.takeIf { it.isNotBlank() }
        ?: io.nekohasekai.sagernet.nobody.core.NbPrefs.probeUrl.ifBlank { DataStore.connectionTestURL }

    suspend fun doTest(profile: ProxyEntity): Int {
        return TestInstance(profile, link, timeout).doTest()
    }

}