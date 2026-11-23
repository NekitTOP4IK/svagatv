package com.github.andreyasadchy.xtra.devtools

import android.app.Application
import android.content.Context
import okhttp3.Interceptor

/**
 * Entry point to developer tools. The implementation lives only in the `debug`
 * source set (`DebugDevTools`); every other build type, release included, gets the
 * no-op below because the class is simply not compiled into it.
 */
object DevTools {

    interface Hooks {
        val isAvailable: Boolean
        fun install(application: Application)
        fun svagaInterceptors(context: Context): List<Interceptor>
        fun openMenu(context: Context)
    }

    private object NoOp : Hooks {
        override val isAvailable = false
        override fun install(application: Application) = Unit
        override fun svagaInterceptors(context: Context): List<Interceptor> = emptyList()
        override fun openMenu(context: Context) = Unit
    }

    private val hooks: Hooks by lazy {
        try {
            Class.forName("com.github.andreyasadchy.xtra.devtools.DebugDevTools")
                .getField("INSTANCE")
                .get(null) as Hooks
        } catch (_: Throwable) {
            NoOp
        }
    }

    val isAvailable: Boolean get() = hooks.isAvailable

    fun install(application: Application) = hooks.install(application)

    fun svagaInterceptors(context: Context): List<Interceptor> = hooks.svagaInterceptors(context)

    fun openMenu(context: Context) = hooks.openMenu(context)
}
