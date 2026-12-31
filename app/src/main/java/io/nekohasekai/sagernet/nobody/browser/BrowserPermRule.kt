package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.content.Context
import io.nekohasekai.sagernet.nobody.core.NbPermAsk

object BrowserPermRule {

    const val ALLOWED = 1
    const val DENIED = 2
    const val PENDING = 0

    fun state(context: Context, keys: List<String>, host: String): Int {
        var pending = false
        for (key in keys) {
            when (SitePerms.getFor(context, key, host)) {
                SitePerms.ALLOW -> Unit
                SitePerms.DENY -> return DENIED
                else -> pending = true
            }
        }
        return if (pending) PENDING else ALLOWED
    }

    fun apply(
        context: Context,
        keys: List<String>,
        host: String,
        choice: Int,
        onSite: ((Boolean) -> Unit)? = null,
    ): Boolean = when (choice) {
        NbPermAsk.ONCE -> true
        NbPermAsk.SITE -> {
            if (host.isNotBlank()) keys.forEach { SitePerms.setFor(context, it, host, SitePerms.ALLOW) }
            onSite?.invoke(true)
            true
        }
        NbPermAsk.ALWAYS -> {
            keys.forEach { SitePerms.set(context, it, SitePerms.ALLOW) }
            true
        }
        else -> {
            if (host.isNotBlank()) {
                keys.forEach { SitePerms.setFor(context, it, host, SitePerms.DENY) }
            } else {
                keys.forEach { SitePerms.set(context, it, SitePerms.DENY) }
            }
            onSite?.invoke(false)
            false
        }
    }

    fun ask(
        activity: Activity,
        title: CharSequence,
        message: CharSequence?,
        keys: List<String>,
        host: String,
        siteLabel: String = "该网站",
        onSite: ((Boolean) -> Unit)? = null,
        onGrant: () -> Unit,
        onDeny: () -> Unit,
    ) {
        when (state(activity, keys, host)) {
            ALLOWED -> onGrant()
            DENIED -> onDeny()
            else -> NbPermAsk.ask(activity, title, message, siteLabel) { choice ->
                if (apply(activity, keys, host, choice, onSite)) onGrant() else onDeny()
            }
        }
    }
}
