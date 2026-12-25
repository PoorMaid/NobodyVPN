package io.nekohasekai.sagernet.ui

import android.os.Bundle
import io.nekohasekai.sagernet.utils.Theme

class AntiLostActivity : androidx.appcompat.app.AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        Theme.apply(this)
        super.onCreate(savedInstanceState)
        io.nekohasekai.sagernet.nobody.NbPalette.apply(this)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, AntiLostFragment())
                .commitAllowingStateLoss()
        }
    }
}
