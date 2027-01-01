package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

object BrowserTts {

    const val STATE_IDLE = 0
    const val STATE_SPEAKING = 1
    const val STATE_PAUSED = 2

    const val SCRIPT_EXTRACT = "(function(){var pick=document.querySelector('article')||document.querySelector('main')||document.body;" +
        "if(!pick)return '';var drop=pick.querySelectorAll('script,style,nav,footer,aside,form,button,select,noscript');" +
        "for(var i=0;i<drop.length;i++){drop[i].textContent='';}" +
        "var raw=pick.innerText||'';var lines=raw.split(/\\n+/);var out=[];" +
        "for(var j=0;j<lines.length;j++){var s=lines[j].replace(/\\s+/g,' ').trim();if(s.length>1)out.push(s);}" +
        "return out.join('。').slice(0,20000);})()"

    private var engine: TextToSpeech? = null
    private var ready = false
    private var state = STATE_IDLE
    private var lastText = ""
    private var lastTitle = ""
    private var pending: ((Boolean) -> Unit)? = null
    private var watcher: ((Int) -> Unit)? = null

    fun state(): Int = state

    fun speaking(): Boolean = state != STATE_IDLE

    fun onStateChange(listener: ((Int) -> Unit)?) {
        watcher = listener
    }

    private fun notifyState() {
        val listener = watcher ?: return
        val value = state
        io.nekohasekai.sagernet.nobody.NbUi.post { runCatching { listener(value) } }
    }

    fun init(context: Context, onReady: ((Boolean) -> Unit)? = null) {
        val current = engine
        if (current != null && ready) {
            onReady?.invoke(true)
            return
        }
        pending = onReady
        engine?.shutdown()
        engine = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            val callback = pending
            pending = null
            if (ready) attach() else stop()
            io.nekohasekai.sagernet.nobody.NbUi.post { runCatching { callback?.invoke(ready) } }
        }
    }

    private fun attach() {
        val tts = engine ?: return
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                state = STATE_SPEAKING
                notifyState()
            }

            override fun onDone(utteranceId: String?) {
                state = STATE_IDLE
                notifyState()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                state = STATE_IDLE
                notifyState()
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                state = STATE_IDLE
                notifyState()
            }
        })
    }

    private fun applyVoice(text: String) {
        val tts = engine ?: return
        val chinese = text.any { it.code in 0x4E00..0x9FFF }
        val locale = if (chinese) Locale.CHINA else Locale.US
        val supported = runCatching { tts.isLanguageAvailable(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (supported >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        tts.setSpeechRate((BrowserStore.ttsRate / 100f).coerceIn(0.4f, 2.2f))
        tts.setPitch((BrowserStore.ttsPitch / 100f).coerceIn(0.5f, 2f))
    }

    fun speak(context: Context, text: String, title: String = ""): String? {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return "没有可朗读的文字"
        lastText = clean
        lastTitle = title
        val run = {
            val tts = engine
            if (tts == null || !ready) {
                "语音引擎未就绪"
            } else {
                applyVoice(clean)
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "nobody-page")
                } else {
                    @Suppress("DEPRECATION")
                    tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null)
                }
                state = STATE_SPEAKING
                notifyState()
                if (mode == TextToSpeech.ERROR) "朗读启动失败" else null
            }
        }
        if (engine == null || !ready) {
            var failure: String? = null
            init(context) { ok ->
                if (!ok) {
                    failure = "系统没有可用的语音引擎，请先在系统设置里安装或启用语音服务"
                    state = STATE_IDLE
                    notifyState()
                } else {
                    run()
                }
            }
            return null
        }
        return run()
    }

    fun pause(): Boolean {
        val tts = engine ?: return false
        if (state != STATE_SPEAKING) return false
        val done = runCatching { tts.stop() }.isSuccess
        if (done) {
            state = STATE_PAUSED
            notifyState()
        }
        return done
    }

    fun resume(): Boolean {
        if (state != STATE_PAUSED || lastText.isBlank()) return false
        val tts = engine ?: return false
        applyVoice(lastText)
        val mode = tts.speak(lastText, TextToSpeech.QUEUE_FLUSH, null, "nobody-page")
        state = STATE_SPEAKING
        notifyState()
        return mode != TextToSpeech.ERROR
    }

    fun stop() {
        runCatching { engine?.stop() }
        if (state != STATE_IDLE) {
            state = STATE_IDLE
            notifyState()
        }
    }

    fun release() {
        stop()
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
        watcher = null
    }

    fun describe(): String {
        val parts = ArrayList<String>()
        parts.add("语速 " + BrowserStore.ttsRate + "%")
        parts.add("音调 " + BrowserStore.ttsPitch + "%")
        parts.add(
            when (state) {
                STATE_SPEAKING -> "正在朗读"
                STATE_PAUSED -> "已暂停"
                else -> "空闲"
            }
        )
        if (lastTitle.isNotBlank()) parts.add("内容：" + lastTitle)
        return parts.joinToString(" · ")
    }
}