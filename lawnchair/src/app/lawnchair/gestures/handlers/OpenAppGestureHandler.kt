// Modified by Fugueti Launcher contributors (2026): see the "Fugueti" comments below.
package app.lawnchair.gestures.handlers

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.util.Log
import androidx.core.content.getSystemService
import app.lawnchair.LawnchairLauncher
import app.lawnchair.util.ComponentKeySerializer
import app.lawnchair.util.IntentSerializer
import app.lawnchair.util.UserHandlerSerializer
import com.android.launcher3.util.ComponentKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

class OpenAppGestureHandler(
    context: Context,
    private val target: OpenAppTarget,
) : GestureHandler(context) {

    override suspend fun onTrigger(launcher: LawnchairLauncher) {
        when (target) {
            is OpenAppTarget.App -> {
                val key = target.key
                val launcherApps = launcher.getSystemService<LauncherApps>() ?: return
                try {
                    launcherApps.startMainActivity(key.componentName, key.user, null, null)
                } catch (e: Exception) {
                    // Fugueti: apps rename or switch their start screen (icon aliases); open the
                    // one the app has now. None means that the app is gone or disabled.
                    Log.w("OpenAppGestureHandler", "Cannot open ${key.componentName}", e)
                    val current = launcherApps.getActivityList(key.componentName.packageName, key.user).firstOrNull()
                        ?: throw ActivityNotFoundException("${key.componentName.packageName} has no app to open")
                    launcherApps.startMainActivity(current.componentName, key.user, null, null)
                }
            }

            // Fugueti: upstream left shortcuts unimplemented.
            is OpenAppTarget.Shortcut -> {
                val shortcut: OpenAppTarget.Shortcut = target
                runCatching {
                    launcher.getSystemService<LauncherApps>()?.startShortcut(
                        shortcut.packageName,
                        shortcut.id,
                        null,
                        null,
                        shortcut.user,
                    )
                }.onFailure { app.fugueti.gestures.actions.ActionErrors.report(launcher, it) }
            }
        }
    }
}

@Serializable
sealed class OpenAppTarget {
    @Serializable
    @SerialName("app")
    data class App(
        @Serializable(ComponentKeySerializer::class) val key: ComponentKey,
    ) : OpenAppTarget()

    @Serializable
    @SerialName("shortcut")
    data class Shortcut(
        @Serializable(IntentSerializer::class) val intent: Intent,
        @Serializable(UserHandlerSerializer::class) val user: UserHandle,
        val packageName: String,
        val id: String,
    ) : OpenAppTarget()
}
