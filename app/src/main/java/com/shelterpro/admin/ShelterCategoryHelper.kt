package com.shelterpro.admin

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.shelterpro.model.AppCategory
import com.shelterpro.model.AppInfo

object ShelterCategoryHelper {

    data class CategorizedApp(
        val appInfo: AppInfo,
        val category: AppCategory,
    )

    fun classifyAll(context: Context, packageNames: Collection<String>): List<CategorizedApp> {
        val packageManager = context.packageManager
        val results = mutableListOf<CategorizedApp>()
        for (packageName in packageNames) {
            val applicationInfo = runCatching {
                packageManager.getApplicationInfo(packageName,
                    PackageManager.MATCH_UNINSTALLED_PACKAGES)
            }.getOrNull() ?: continue
            val label = runCatching { packageManager.getApplicationLabel(applicationInfo).toString() }
                .getOrElse { packageName }
            val isSystem = (applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val category = AppCategory.fromInfo(applicationInfo, packageName)
            val appInfo = AppInfo(
                packageName = packageName,
                label = label,
                isFrozen = false,
                isSystem = isSystem,
            )
            results.add(CategorizedApp(appInfo, category))
        }
        return results.sortedBy { it.appInfo.label.lowercase() }
    }

    fun groupByCategory(items: List<CategorizedApp>): Map<AppCategory, List<CategorizedApp>> =
        items.groupBy { it.category }
            .toSortedMap(compareBy { it.label })
}
