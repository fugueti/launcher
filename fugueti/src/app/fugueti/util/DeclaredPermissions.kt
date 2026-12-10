package app.fugueti.util

import android.content.Context
import android.content.pm.PackageManager

/**
 * True when this build's manifest asks for [permission]. The Play version removes some
 * permissions (contacts, photos and videos), so settings that need them are hidden there.
 */
fun Context.declaresPermission(permission: String): Boolean = try {
    packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        .requestedPermissions?.contains(permission) == true
} catch (_: PackageManager.NameNotFoundException) {
    false
}
