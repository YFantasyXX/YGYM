package com.fgym.util

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * 休息倒计时的语音播报。
 *
 * 大重量组间经常不看屏幕：手机放在架子上、手上戴着助力带。
 * 只在最后几秒报数，不用一直念。
 *
 * 用系统 TTS，不打包语音包：打包会多几十 MB，而系统引擎在国行 ROM 上
 * 基本都带中文。引擎起不来就静默失败——播报是锦上添花，不能因为它
 * 让休息倒计时本身出问题。
 */
object RestVoice {

    private var engine: TextToSpeech? = null
    private var ready = false
    /** 引擎还没初始化完就要说的话，先存一句，就绪后补播 */
    private var pending: String? = null
    /** 引擎初始化失败时不要再反复重试，每次点开 App 只试一次 */
    private var failed = false

    fun ensure(context: Context) {
        if (engine != null || failed) return
        val app = context.applicationContext
        engine = TextToSpeech(app) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (!ready) {
                failed = true
                return@TextToSpeech
            }
            runCatching {
                val result = engine?.setLanguage(Locale.CHINA)
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    // 没有中文引擎：报英文数字也比乱念中文强
                    engine?.language = Locale.US
                }
            }
            pending?.let { text ->
                pending = null
                speak(text)
            }
        }
    }

    /**
     * 播报一句。
     *
     * QUEUE_FLUSH 而不是 QUEUE_ADD：倒计时每秒都在推进，
     * 上一句还没念完就该被新数字顶掉，否则会积压成一串过时的数字。
     */
    fun speak(text: String) {
        val tts = engine ?: return
        if (!ready) {
            pending = text
            return
        }
        runCatching {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "rest-$text")
        }
    }

    fun stop() {
        runCatching { engine?.stop() }
        pending = null
    }

    /** 退出训练页时释放；下次用到会重新初始化 */
    fun shutdown() {
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
        pending = null
    }
}
