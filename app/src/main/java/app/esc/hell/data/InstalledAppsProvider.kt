package app.esc.hell.data

import android.content.Context
import android.util.LruCache

object InstalledAppsProvider {
    private val labelCache = LruCache<String, String>(64)

    /** The app's user-visible name, for notices like "Firefox is off". */
    fun getAppLabelByPackage(context: Context, packageName: String): String {
        labelCache.get(packageName)?.let { return it }
        val label = try {
            val pm = context.packageManager
            pm.getApplicationInfo(packageName, 0).loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: return packageName.substringAfterLast('.')
        labelCache.put(packageName, label)
        return label
    }
}
