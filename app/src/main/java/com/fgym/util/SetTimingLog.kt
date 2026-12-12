package com.fgym.util

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 组内计时的诊断日志。
 *
 * 为什么单独存一份：`11s` / `4h00` 这类问题没有真机日志时只能靠猜，
 * 而 `SetClock` 的锚点每次被谁重设、重设前后的值是多少，恰恰是判断
 * 「时长被截短」还是「时长被晾大」的唯一证据。
 *
 * 只记录锚点变化和打勾这两个低频事件，不按秒写盘；文件超过上限就从头开始，
 * 避免长期训练把日志堆到几 MB。诊断包会把 `logs/` 一起打进去，所以不需要
 * 额外的分享入口。
 */
object SetTimingLog {

    private const val LOG_DIR = "logs"
    private const val FILE_NAME = "set-timing.log"
    private const val MAX_BYTES = 128 * 1024L
    private val lock = Any()

    fun record(context: Context, message: String) {
        runCatching {
            synchronized(lock) {
                val dir = context.getExternalFilesDir(LOG_DIR)
                    ?: File(context.filesDir, LOG_DIR).also { if (!it.exists()) it.mkdirs() }
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, FILE_NAME)
                if (file.exists() && file.length() > MAX_BYTES) {
                    // 直接清空而不是滚动多份：诊断时看最近的几十行就够，
                    // 多份文件反而要一份份翻
                    file.writeText("")
                }
                val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                file.appendText("$stamp $message\n")
            }
        }
    }

    fun path(context: Context): File =
        File(
            context.getExternalFilesDir(LOG_DIR) ?: File(context.filesDir, LOG_DIR),
            FILE_NAME,
        )
}
