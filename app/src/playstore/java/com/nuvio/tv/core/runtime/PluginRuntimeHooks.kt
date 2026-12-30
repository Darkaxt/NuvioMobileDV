package com.nuvio.tv.core.runtime

import android.app.Activity
import android.app.Application
import android.content.Context

object PluginRuntimeHooks {
    fun onApplicationCreate(application: Application) = Unit

    fun forgetAccount(context: Context) = Unit

    fun onActivityCreate(activity: Activity) = Unit

    fun onActivityDestroy() = Unit
}
