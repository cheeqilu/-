package com.example.videoalarm

import java.util.Locale

/**
 * Local hints only. Build fields can be incomplete or modified, so they never
 * grant access, decide whether an alarm can run, or select an external component.
 */
class DeviceGuide private constructor(
    val brand: String,
    val model: String,
    val androidVersion: String,
    val versionHint: String,
    val steps: List<String>
) {
    val deviceLabel: String
        get() = when {
            model.equals("V2453A", true) && brand == "iQOO" -> "iQOO Z10 Turbo Pro · V2453A"
            model == UNKNOWN_MODEL -> brand
            brand == "Google Pixel" && model.startsWith("Pixel ", true) -> "Google $model"
            brand == UNKNOWN_BRAND || model.startsWith(brand, ignoreCase = true) -> model
            else -> "$brand · $model"
        }

    val disclaimer: String
        get() = "品牌与型号只在本机用于显示建议。路径仅供参考，应用无法核实厂商开关。请按需手动检查，无需关闭全局省电。"

    companion object {
        private const val UNKNOWN_BRAND = "其他品牌"
        private const val UNKNOWN_MODEL = "型号未知"

        private val versions = mapOf(
            26 to "8.0", 27 to "8.1", 28 to "9", 29 to "10", 30 to "11", 31 to "12",
            32 to "12L", 33 to "13", 34 to "14", 35 to "15", 36 to "16", 37 to "17"
        )

        fun detect(brand: String?, manufacturer: String?, model: String?, sdk: Int): DeviceGuide {
            val product = clean(model)
            val label = clean(brand)
            val maker = clean(manufacturer)
            val detected = family(label) ?: family(maker)
            val hint = when (sdk) {
                in 26..30 -> "检查应用通知及闹钟通知类别的声音和弹出方式。此版本无需单独申请精确闹钟。"
                31, 32 -> "检查应用通知和「闹钟和提醒」特殊访问权限。"
                33 -> "提醒需要通知权限和精确闹钟权限，请分别检查。"
                in 34..37 -> "提醒需要通知和精确闹钟权限。想在锁屏自动播放，还要检查系统全屏提醒并打开应用内开关。"
                else -> "此系统版本未列入适配范围，请查看系统权限并先测试提醒。"
            }
            val device = refine(detected, product)
            return DeviceGuide(
                brand = device?.title ?: label.ifBlank { maker.ifBlank { UNKNOWN_BRAND } },
                model = product.ifBlank { UNKNOWN_MODEL },
                androidVersion = versions[sdk]?.let { "Android $it" } ?: "Android API $sdk",
                versionHint = hint,
                steps = suggestions(device, product)
            )
        }

        private fun clean(raw: String?): String {
            val value = raw.orEmpty().take(96).filterNot {
                it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt()
            }.trim().replace(Regex("\\s+"), " ")
            return if (value.lowercase(Locale.ROOT) in setOf("unknown", "null", "n/a")) "" else value
        }

        private enum class Device(val title: String) {
            XIAOMI("小米"), REDMI("Redmi"), POCO("POCO"),
            OPPO("OPPO"), ONEPLUS("一加"), REALME("realme"),
            VIVO("vivo"), IQOO("iQOO"), HUAWEI("华为"), HONOR("荣耀"),
            SAMSUNG("三星"), GOOGLE("Google"), PIXEL("Google Pixel")
        }

        private fun family(name: String): Device? = when (name.uppercase(Locale.ROOT)) {
            "XIAOMI", "MI", "小米" -> Device.XIAOMI
            "REDMI", "红米" -> Device.REDMI
            "POCO", "POCOPHONE" -> Device.POCO
            "OPPO" -> Device.OPPO
            "ONEPLUS", "ONE PLUS", "一加" -> Device.ONEPLUS
            "REALME", "真我" -> Device.REALME
            "VIVO" -> Device.VIVO
            "IQOO" -> Device.IQOO
            "HUAWEI", "华为" -> Device.HUAWEI
            "HONOR", "荣耀" -> Device.HONOR
            "SAMSUNG", "三星" -> Device.SAMSUNG
            "GOOGLE" -> Device.GOOGLE
            "PIXEL", "GOOGLE PIXEL" -> Device.PIXEL
            else -> null
        }

        // Some sub-brands report the parent as both BRAND and MANUFACTURER.
        // Never use ambiguous product codes to infer the vendor or Android skin.
        private fun refine(device: Device?, product: String): Device? {
            val prefix = family(product.substringBefore(' '))
            return when {
                product.equals("V2453A", true) && (device == Device.VIVO || device == Device.IQOO) -> Device.IQOO
                device == null -> prefix
                device == Device.GOOGLE && (prefix == Device.PIXEL ||
                    product.startsWith("Google Pixel ", true)) -> Device.PIXEL
                device == Device.XIAOMI && prefix in listOf(Device.REDMI, Device.POCO) -> prefix
                device == Device.OPPO && prefix in listOf(Device.ONEPLUS, Device.REALME) -> prefix
                device == Device.VIVO && prefix == Device.IQOO -> prefix
                device == Device.HUAWEI && prefix == Device.HONOR -> prefix
                else -> device
            }
        }

        private fun suggestions(device: Device?, product: String): List<String> {
            val steps = when (device) {
                Device.XIAOMI, Device.REDMI, Device.POCO -> listOf(
                    "在「设置」中搜索「锁屏通知」，找到视频闹钟，检查是否允许显示提醒。",
                    if (device == Device.REDMI && product.equals("Redmi 13C", true))
                        "重启后漏响时，可在「设置 → 应用 → 权限 → 后台自启动」查看本应用的设置。"
                    else "若重启并解锁后漏响，可在设置中搜索「自启动」，查看视频闹钟的状态。"
                )
                Device.OPPO, Device.ONEPLUS, Device.REALME -> listOf(
                    "长按视频闹钟图标，进入「应用信息 → 通知管理」，查看锁屏和横幅提醒。",
                    "若待机后漏响，可在应用信息中查看「电池使用」或「后台活动」是否受限。"
                )
                Device.VIVO, Device.IQOO -> listOf(
                    "如果解锁后才播放，请在系统设置中搜索「锁屏显示」或「显示在锁屏」，查看是否允许视频闹钟。",
                    "在权限管理中查找「后台弹出界面」。如有该项且希望自动播放，请只为视频闹钟开启。锁屏通知和亮屏提醒是另外的选项。",
                    "若亮屏时才收到闹钟，在设置中搜索「后台耗电管理」或「后台高耗电」，检查视频闹钟是否允许后台运行。再核对本应用的「自启动」。"
                )
                Device.HUAWEI -> listOf(
                    "在支持安卓应用的华为设备上，进入「设置 → 通知」，检查视频闹钟的锁屏通知。",
                    "若重启并解锁后漏响，可搜索「应用启动管理」，查看本应用的启动和后台运行设置。"
                )
                Device.HONOR -> listOf(
                    "在「应用管理」中找到视频闹钟，进入「通知管理」检查锁屏通知。",
                    "有声音但屏幕未点亮时，可搜索「通知亮屏提示」。亮屏提示不保证全屏播放。"
                )
                Device.SAMSUNG -> listOf(
                    "打开「设置 → 通知 → 应用通知」，查看视频闹钟的通知类别和锁屏显示方式。",
                    "若长时间待机后漏响，搜索「后台使用限制」，查看本应用是否在休眠或深度休眠列表中。"
                )
                Device.PIXEL -> listOf(
                    "在「设置 → 通知」中检查锁屏通知，并查看视频闹钟的通知类别是否静音。",
                    "若只在特定时段无声，请检查「勿扰」或「模式」中的闹钟设置。"
                )
                else -> listOf(
                    "长按视频闹钟图标，进入「应用信息 → 通知」，检查提醒声音和锁屏显示。",
                    "若仅在待机后漏响，可在应用信息中查看本应用的电池使用限制。"
                )
            }
            val foldingModel = Regex("""\b(fold|flip)\d*\b""", RegexOption.IGNORE_CASE)
            return if (foldingModel.containsMatchIn(product)) {
                steps + "折叠屏可分别在合上和展开时锁屏测试，确认常用屏幕能收到提醒。"
            } else steps
        }
    }
}
