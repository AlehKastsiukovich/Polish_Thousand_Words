package com.polish.thousand

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference

/**
 * The started activity, needed only to show the Google account picker.
 * Must be registered in [Application.onCreate], before the first activity starts.
 */
object CurrentActivity : Application.ActivityLifecycleCallbacks {
    private var reference = WeakReference<Activity>(null)

    fun register(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
    }

    internal fun get(): Activity? = reference.get()

    override fun onActivityStarted(activity: Activity) {
        reference = WeakReference(activity)
    }

    override fun onActivityStopped(activity: Activity) {
        if (reference.get() === activity) reference.clear()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
