package com.chery.eq7.launcher.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Inspects real Android Automotive CarPropertyManager properties on the actual Chery eQ7
 * firmware so proprietary vendor IDs (drive mode, regen, pedal %, etc.) can be discovered
 * directly instead of guessing fake IDs.
 */
object VhalScanner {
    fun scanAllProperties(carApi: CarApiDataSource): String {
        val pm = carApi.propertyManager
            ?: return "CarPropertyManager not connected.\nRun this on the Chery eQ7 head unit with android.car service active."

        val sb = StringBuilder()
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("=== Chery eQ7 Real VHAL Property Dump ($ts) ===")
        return try {
            val configs = pm.javaClass.getMethod("getPropertyList").invoke(pm) as? List<*>
            if (configs.isNullOrEmpty()) {
                sb.appendLine("No properties returned by getPropertyList().")
                return sb.toString()
            }
            val getProp = runCatching {
                pm.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            }.getOrNull()

            sb.appendLine("Total properties exposed: ${configs.size}")
            sb.appendLine("--------------------------------------------")
            for (cfg in configs) {
                if (cfg == null) continue
                val id = runCatching { cfg.javaClass.getMethod("getPropertyId").invoke(cfg) as Int }.getOrNull() ?: continue
                val access = runCatching { cfg.javaClass.getMethod("getAccess").invoke(cfg) }.getOrNull()
                val areaIds = runCatching {
                    (cfg.javaClass.getMethod("getAreaIds").invoke(cfg) as? IntArray)?.joinToString(",")
                }.getOrNull() ?: "0"
                val firstArea = areaIds.split(",").firstOrNull()?.toIntOrNull() ?: 0
                val rawVal = runCatching {
                    val cpv = getProp?.invoke(pm, id, firstArea)
                    cpv?.javaClass?.getMethod("getValue")?.invoke(cpv)
                }.getOrNull()
                val hex = "0x" + id.toUInt().toString(16).uppercase(Locale.US)
                sb.appendLine("$hex ($id) | access=$access | areas=[$areaIds] | value=${rawVal ?: "N/A"}")
            }
            sb.toString()
        } catch (t: Throwable) {
            sb.appendLine("Scan failed: ${t.javaClass.simpleName}: ${t.message}")
            sb.toString()
        }
    }

    fun exportToFile(context: Context, content: String): String {
        return try {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val file = File(dir, "chery_eq7_vhal_dump.txt")
            file.writeText(content)
            file.absolutePath
        } catch (t: Throwable) {
            "Export error: ${t.message}"
        }
    }
}
