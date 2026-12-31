package io.nekohasekai.sagernet.ui

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.utils.Theme

abstract class ThemedActivity : AppCompatActivity {
    constructor() : super()
    constructor(contentLayoutId: Int) : super(contentLayoutId)

    override fun onResume() {
        super.onResume()
        io.nekohasekai.sagernet.nobody.NbBar.polishAll(this)
    }

    var themeResId = 0
    var uiMode = 0
    open val isDialog = false

    override fun onCreate(savedInstanceState: Bundle?) {
        if (!isDialog) {
            setTheme(
                if (io.nekohasekai.sagernet.nobody.NbPalette.isDark(this)) {
                    R.style.Theme_Nobody_Dark
                } else {
                    R.style.Theme_Nobody_Light
                }
            )
            io.nekohasekai.sagernet.nobody.NbPalette.apply(this)
        } else {
            Theme.applyDialog(this)
        }

        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                io.nekohasekai.sagernet.nobody.NbPalette.pageBackground(this)
            )
        )
        io.nekohasekai.sagernet.nobody.NbPalette.applySystemBars(this)
        if (!isDialog) {
            window.decorView.post {
                runCatching {
                    val content = findViewById<android.view.ViewGroup>(android.R.id.content)
                    content?.getChildAt(0)?.let { io.nekohasekai.sagernet.nobody.NbGlass.apply(it) }
                }
            }
        }

        io.nekohasekai.sagernet.nobody.NbBar.polishAll(this)

        uiMode = resources.configuration.uiMode

        if (Build.VERSION.SDK_INT >= 35) {
            ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { _, insets ->
                val top = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
                findViewById<AppBarLayout>(R.id.appbar)?.apply {
                    updatePadding(top = top)
//                Logs.w("appbar $top")
                }
//            findViewById<NavigationView>(R.id.nav_view)?.apply {
//                updatePadding(top = top)
//            }
                insets
            }
        }
    }

    override fun setTheme(resId: Int) {
        super.setTheme(resId)

        themeResId = resId
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        if (newConfig.uiMode != uiMode) {
            uiMode = newConfig.uiMode
            ActivityCompat.recreate(this)
        }
    }

    fun snackbar(@StringRes resId: Int): Snackbar = snackbar("").setText(resId)
    fun snackbar(text: CharSequence): Snackbar = snackbarInternal(text).apply {
        view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text).apply {
            maxLines = 10
        }
    }

    internal open fun snackbarInternal(text: CharSequence): Snackbar = throw NotImplementedError()

}