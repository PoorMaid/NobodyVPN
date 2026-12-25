package io.nekohasekai.sagernet.nobody

import android.os.Bundle
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ui.ThemedActivity

class ServerListActivity : ThemedActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val host = findViewById<android.view.View>(android.R.id.content)
        if (host != null) NbInsets.applyBottom(host)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, ServersFragment())
                .commitAllowingStateLoss()
        }
    }
}
