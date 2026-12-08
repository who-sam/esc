package app.esc.hell.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.os.Process
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.esc.hell.core.platform.getLauncherPackages
import app.esc.hell.model.InstalledAppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object InstalledAppsProvider {
    private val iconCache = LruCache<String, ImageBitmap>(180)
    private val labelCache = LruCache<String, String>(260)

    suspend fun loadInstalledApps(
        context: Context,
        includeSystemApps: Boolean
    ): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val ownPkg = context.packageName
        val launchers = context.getLauncherPackages()
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps

        val rawApps: List<ApplicationInfo> = if (includeSystemApps) {
            pm.getInstalledApplications(0)
                .filter { it.packageName != ownPkg }
        } else {
            val launcherList = launcherApps
                ?.getActivityList(null, Process.myUserHandle())
                ?.mapNotNull { it.applicationInfo }
                ?: emptyList()
            launcherList.filter { it.enabled && it.packageName != ownPkg }
        }

        rawApps
            .filter { it.packageName !in launchers }
            .distinctBy { it.packageName }
            .map { info ->
                val label = getLabel(context, info)
                val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val icon = getIcon(context, info)
                InstalledAppItem(
                    packageName = info.packageName,
                    label = label,
                    isSystemApp = isSystem,
                    icon = icon
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    fun getAppLabelByPackage(context: Context, packageName: String): String {
        labelCache.get(packageName)?.let { return it }
        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            getLabel(context, info)
        } catch (_: Exception) {
            packageName.substringAfterLast('.')
        }
    }

    private fun getLabel(context: Context, info: ApplicationInfo): String {
        labelCache.get(info.packageName)?.let { return it }
        val label = try {
            info.loadLabel(context.packageManager)?.toString()?.takeIf { it.isNotBlank() }
                ?: info.packageName
        } catch (_: Exception) {
            info.packageName
        }
        labelCache.put(info.packageName, label)
        return label
    }

    fun getIconByPackage(context: Context, packageName: String): ImageBitmap? {
        iconCache.get(packageName)?.let { return it }
        return try {
            getIcon(context, context.packageManager.getApplicationInfo(packageName, 0))
        } catch (_: Exception) {
            null
        }
    }

    private fun getIcon(context: Context, info: ApplicationInfo): ImageBitmap? {
        iconCache.get(info.packageName)?.let { return it }
        return try {
            val bitmap = info.loadIcon(context.packageManager)
                ?.toBitmap(width = 108, height = 108)
                ?.asImageBitmap()
            if (bitmap != null) {
                iconCache.put(info.packageName, bitmap)
            }
            bitmap
        } catch (_: Exception) {
            null
        }
    }
}
