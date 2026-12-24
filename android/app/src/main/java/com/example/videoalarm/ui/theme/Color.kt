package com.example.videoalarm.ui.theme

// Stable keys keep old selections valid if swatches are rearranged.
internal enum class Palette(val key: String, val title: String, val ink: Int, val petal: Int, val sky: Int) {
    BLUE("blue", "晨雾蓝", 0x356299, 0x9DC6F8, 0xFFE3BD),
    MINT("mint", "薄荷绿", 0x226B5D, 0x93D9C3, 0xFFE6BB),
    LILAC("lilac", "雾藤紫", 0x67519A, 0xCBB8FA, 0xFFD6D8),
    PEACH("peach", "杏桃橙", 0x984D2B, 0xFFB997, 0xFFE8AF),
    ROSE("rose", "玫瑰粉", 0x954662, 0xF7ACC6, 0xFFE0BC),
    OAT("oat", "燕麦棕", 0x73583D, 0xDEBF9C, 0xFFF0BF)
}

internal enum class LightMode(val key: String, val title: String) {
    AUTO("auto", "跟随系统"), LIGHT("light", "浅色"), DARK("dark", "深色")
}

internal data class Look(val palette: Palette = Palette.BLUE, val mode: LightMode = LightMode.AUTO) {
    fun dark(system: Boolean) = mode == LightMode.DARK || (mode == LightMode.AUTO && system)
    companion object {
        fun from(palette: String?, mode: String?) = Look(
            Palette.entries.firstOrNull { it.key == palette } ?: Palette.BLUE,
            LightMode.entries.firstOrNull { it.key == mode } ?: LightMode.AUTO
        )
    }
}

internal fun mix(a: Int, b: Int, percent: Int): Int {
    fun channel(shift: Int) =
        ((((a shr shift) and 255) * (100 - percent) + ((b shr shift) and 255) * percent + 50) / 100) shl shift
    return channel(16) or channel(8) or channel(0)
}

internal class Tones(val palette: Palette, val dark: Boolean) {
    val primary = if (dark) palette.petal else palette.ink
    val onPrimary = if (dark) mix(0x10131A, palette.ink, 14) else 0xFFFFFF
    val background = if (dark) mix(0x101217, palette.ink, 9) else mix(0xFBFBFC, palette.petal, 11)
    val panel = if (dark) mix(0x202229, palette.ink, 12) else 0xFFFFFF
    val soft = if (dark) mix(panel, palette.petal, 9) else mix(panel, palette.petal, 18)
    val tint = if (dark) mix(panel, palette.petal, 19) else mix(panel, palette.petal, 39)
    val text = if (dark) mix(0xFFFFFF, palette.petal, 9) else mix(0x151C28, palette.ink, 22)
    val muted = if (dark) mix(text, 0x888991, 41) else mix(0x49515E, palette.ink, 25)
    val edge = if (dark) mix(panel, palette.petal, 24) else mix(0xF1F2F5, palette.ink, 16)
    val hero = if (dark) mix(panel, palette.ink, 24) else mix(panel, palette.petal, 36)
}
