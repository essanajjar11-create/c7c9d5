package com.c7c9d5.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

enum class OemSkin(val displayName: String) {
    STOCK("Stock Android"),
    HYPEROS_MIUI("Xiaomi HyperOS / MIUI"),
    ONEUI("Samsung One UI"),
    COLOROS_OXYGEN("OPPO ColorOS / OnePlus OxygenOS"),
    ORIGINOS_FUNTOUCH("vivo OriginOS / FuntouchOS"),
    EMUI_MAGIC("Huawei EMUI / Honor MagicOS")
}

data class GuardExemptionAction(
    val id: String,
    val title: String,
    val description: String,
    val intent: Intent
)

data class OemBatteryGuardStatus(
    val oemSkin: OemSkin,
    val hasAllFilesAccess: Boolean,
    val isBatteryOptimizationIgnored: Boolean,
    val actions: List<GuardExemptionAction>
) {
    val allClear: Boolean
        get() = hasAllFilesAccess && isBatteryOptimizationIgnored
}

/**
 * Detects OEM background-kill skins (HyperOS/MIUI, OneUI, ColorOS, etc.), battery optimization
 * state, and All Files Access (MANAGE_EXTERNAL_STORAGE), returning actionable exemption intents.
 */
class OemBatteryGuard(private val context: Context) {

    fun inspect(): OemBatteryGuardStatus {
        val skin = detectOemSkin(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())
        val hasAllFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true

        val actions = mutableListOf<GuardExemptionAction>()

        if (!hasAllFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            actions += GuardExemptionAction(
                id = "all_files_access",
                title = "Grant All Files Access",
                description = "Required for direct DCIM/RAW/Document scanning and timestamp restoration.",
                intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        if (!batteryIgnored) {
            actions += GuardExemptionAction(
                id = "battery_optimization",
                title = "Disable Battery Optimization",
                description = "Keeps long 4K video and overnight background syncs uninterrupted.",
                intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        oemAutostartIntent(skin)?.let { oemIntent ->
            actions += GuardExemptionAction(
                id = "oem_autostart",
                title = "${skin.displayName} Background Guard",
                description = "Allow Autostart and unrestricted background activity on ${skin.displayName}.",
                intent = oemIntent
            )
        }

        return OemBatteryGuardStatus(
            oemSkin = skin,
            hasAllFilesAccess = hasAllFiles,
            isBatteryOptimizationIgnored = batteryIgnored,
            actions = actions
        )
    }

    private fun oemAutostartIntent(skin: OemSkin): Intent? {
        val candidates = when (skin) {
            OemSkin.HYPEROS_MIUI -> listOf(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            )
            OemSkin.ONEUI -> listOf(
                ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")
            )
            OemSkin.COLOROS_OXYGEN -> listOf(
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity")
            )
            OemSkin.ORIGINOS_FUNTOUCH -> listOf(
                ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")
            )
            OemSkin.EMUI_MAGIC -> listOf(
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
            )
            OemSkin.STOCK -> emptyList()
        }

        val pm = context.packageManager
        for (cn in candidates) {
            val intent = Intent().setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pm.resolveActivity(intent, 0) != null) {
                return intent
            }
        }
        return null
    }

    companion object {
        fun detectOemSkin(manufacturer: String, brand: String): OemSkin {
            val combined = "$manufacturer $brand".lowercase(Locale.US)
            return when {
                "xiaomi" in combined || "redmi" in combined || "poco" in combined -> OemSkin.HYPEROS_MIUI
                "samsung" in combined -> OemSkin.ONEUI
                "oppo" in combined || "oneplus" in combined || "realme" in combined -> OemSkin.COLOROS_OXYGEN
                "vivo" in combined || "iqoo" in combined -> OemSkin.ORIGINOS_FUNTOUCH
                "huawei" in combined || "honor" in combined -> OemSkin.EMUI_MAGIC
                else -> OemSkin.STOCK
            }
        }
    }
}
