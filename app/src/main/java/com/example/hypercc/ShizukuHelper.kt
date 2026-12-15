package com.example.hypercc

import android.content.Context

/** Shizuku-free build stub: keeps payment apps clean on non-root Android 11. */
object ShizukuHelper {
    fun binderAlive() = false
    fun granted() = false
    fun ready() = false
    fun requestPermission() {}
    fun connect(ctx: Context) {}
    fun run(cmd: String) {}
    fun setQsDisabled(disabled: Boolean, cb: ((String) -> Unit)? = null) { cb?.invoke("Disabled in Shizuku-free build") }
    fun setShadeDisabled(disabled: Boolean, cb: ((String) -> Unit)? = null) { cb?.invoke("Disabled in Shizuku-free build") }
    fun applyStock() {}
}
