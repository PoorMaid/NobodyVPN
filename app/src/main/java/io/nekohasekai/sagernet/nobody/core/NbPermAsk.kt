package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import io.nekohasekai.sagernet.nobody.NbSheet

object NbPermAsk {

    const val ONCE = 0
    const val SITE = 1
    const val ALWAYS = 2
    const val NEVER = 3

    fun ask(
        activity: Activity,
        title: CharSequence,
        message: CharSequence?,
        siteLabel: String = "该网站",
        onChoice: (Int) -> Unit,
    ) {
        val actions = listOf(
            NbSheet.Action(
                "仅本次允许",
                detail = "这一次放行，下次进入还会再问",
                emphasized = true,
            ) { onChoice(ONCE) },
            NbSheet.Action(
                "允许" + siteLabel,
                detail = "这个网站以后不再询问，直接放行",
            ) { onChoice(SITE) },
            NbSheet.Action(
                "允许所有网站",
                detail = "所有网站都直接放行，可在网站设置里改回",
            ) { onChoice(ALWAYS) },
            NbSheet.Action(
                "一律禁止",
                detail = "这个网站以后直接拒绝，不再弹窗",
                danger = true,
            ) { onChoice(NEVER) },
        )
        NbSheet.showMenu(activity, title, message, actions)
    }
}
