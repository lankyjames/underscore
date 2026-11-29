package com.lankyjames.underscore.diag

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Logs every activity's lifecycle to [DiagLog], with the activity's identity (class name plus
 * an id that differs between instances), so a second instance owning the video surface or a
 * finish that wasn't asked for shows up in the log.
 */
object ActivityDiagnostics : Application.ActivityLifecycleCallbacks {

    /** The activity that was last resumed or created, for "who owns the surface" lines. */
    @Volatile private var current: String = "none"

    fun currentOwner(): String = current

    fun id(activity: Activity): String =
        "${activity.javaClass.simpleName}@${Integer.toHexString(System.identityHashCode(activity))}"

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        current = id(activity)
        DiagLog.log("activity", "${id(activity)} create (${if (savedInstanceState != null) "restored state" else "fresh"}, task ${activity.taskId})")
    }

    override fun onActivityStarted(activity: Activity) = DiagLog.log("activity", "${id(activity)} start")

    override fun onActivityResumed(activity: Activity) {
        current = id(activity)
        DiagLog.log("activity", "${id(activity)} resume")
    }

    override fun onActivityPaused(activity: Activity) = DiagLog.log("activity", "${id(activity)} pause")

    override fun onActivityStopped(activity: Activity) =
        DiagLog.log("activity", "${id(activity)} stop (finishing=${activity.isFinishing}, changingConfig=${activity.isChangingConfigurations})")

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        DiagLog.log("activity", "${id(activity)} destroy (finishing=${activity.isFinishing}, changingConfig=${activity.isChangingConfigurations})")
        if (current == id(activity)) current = "none"
    }
}
