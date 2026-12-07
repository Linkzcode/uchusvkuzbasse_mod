package ru.mesh.expressive.util

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

class DefaultAppIconReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) restoreDefaultAppIcon(context)
    }
}

internal fun restoreDefaultAppIcon(context: Context) {
    val packageManager = context.packageManager
    // Restore the manifest defaults. Enable the standard entry before disabling previous choices.
    for (alias in listOf("Default", "Mesh", "College", "Autist1337")) {
        val component = ComponentName(context, "ru.mesh.expressive.MainActivityAlias" + alias)
        if (packageManager.getComponentEnabledSetting(component) != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
