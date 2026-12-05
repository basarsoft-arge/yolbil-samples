package com.basarsoft.connectedyolbil.ui.theme

// Uygulama tema sistemi, renkler ve tipografi tanimlarini icerir.

import androidx.compose.ui.graphics.Color

class AppColorSet(private val isDark: Boolean) {
    private val controls get() = controlPalette(isDark)
    val ControlSurface get() = controls.surface
    val ControlForeground get() = controls.foreground
    val ControlBorder get() = controls.border
    val AccentForeground get() = controls.accent


    // ----------------- PRIMARY -----------------
    val Primary50 get() = if (isDark) Color(0xFF1B2D3E) else Color(0xFFEDF3F9)
    val Primary100 get() = if (isDark) Color(0xFF243E57) else Color(0xFFE1ECF7)
    val Primary200 get() = if (isDark) Color(0xFF315575) else Color(0xFFC6DDF1)
    val Primary300 get() = if (isDark) Color(0xFF3E6D94) else Color(0xFF9FC6E8)
    val Primary400 get() = if (isDark) Color(0xFF397AB0) else Color(0xFF5D9BCD)
    val Primary500 get() = if (isDark) Color(0xFF245C8E) else Color(0xFF1D639E)
    val Primary600 get() = if (isDark) Color(0xFF1C4B76) else Color(0xFF1A5688)
    val Primary700 get() = if (isDark) Color(0xFF163C5F) else Color(0xFF174870)
    val Primary800 get() = if (isDark) Color(0xFF9DC7EB) else Color(0xFF153D5E)
    val Primary900 get() = if (isDark) Color(0xFFCAE0F4) else Color(0xFF122F49)
    val Primary950 get() = if (isDark) Color(0xFFE7F2FB) else Color(0xFF102235)

    // ----------------- LIME -----------------
    val Lime50 get() = if (isDark) Color(0xFFF7FEE7) else Color(0xFFF7FEE7)
    val Lime100 get() = if (isDark) Color(0xFF274F0A) else Color(0xFFF0FCD7)
    val Lime200 get() = if (isDark) Color(0xFF3E7614) else Color(0xFFE2FABF)
    val Lime300 get() = if (isDark) Color(0xFF51951C) else Color(0xFFD1F9A2)
    val Lime400 get() = if (isDark) Color(0xFF6DBB2E) else Color(0xFFB9F179)
    val Lime500 get() = if (isDark) Color(0xFF87D13E) else Color(0xFFA1E651)
    val Lime600 get() = if (isDark) Color(0xFFA1E651) else Color(0xFF87D13E)
    val Lime700 get() = if (isDark) Color(0xFF4D7C0F) else Color(0xFF4D7C0F)
    val Lime800 get() = if (isDark) Color(0xFFD1F9A2) else Color(0xFF51951C)
    val Lime900 get() = if (isDark) Color(0xFFE2FABF) else Color(0xFF3E7614)
    val Lime950 get() = if (isDark) Color(0xFFF0FCD7) else Color(0xFF274F0A)

    // ----------------- GREEN -----------------
    val Green100 get() = if (isDark) Color(0xFF052E16) else Color(0xFFDCFCE7)
    val Green200 get() = if (isDark) Color(0xFF14532D) else Color(0xFFBBF7D0)
    val Green300 get() = if (isDark) Color(0xFF166534) else Color(0xFF86EFAC)
    val Green400 get() = if (isDark) Color(0xFF15803D) else Color(0xFF4ADE80)
    val Green500 get() = if (isDark) Color(0xFF16A34A) else Color(0xFF22C55E)
    val Green600 get() = if (isDark) Color(0xFF22C55E) else Color(0xFF16A34A)
    val Green700 get() = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val Green800 get() = if (isDark) Color(0xFF86EFAC) else Color(0xFF166534)
    val Green900 get() = if (isDark) Color(0xFFBBF7D0) else Color(0xFF14532D)
    val Green950 get() = if (isDark) Color(0xFFDCFCE7) else Color(0xFF052E16)

    // ----------------- BLUE -----------------
    val Blue100 get() = if (isDark) Color(0xFF172554) else Color(0xFFDBEAFE)
    val Blue200 get() = if (isDark) Color(0xFF1E3A8A) else Color(0xFFBFDBFE)
    val Blue300 get() = if (isDark) Color(0xFF1E40AF) else Color(0xFF93C5FD)
    val Blue400 get() = if (isDark) Color(0xFF1D4ED8) else Color(0xFF60A5FA)
    val Blue500 get() = if (isDark) Color(0xFF2563EB) else Color(0xFF3B82F6)
    val Blue600 get() = if (isDark) Color(0xFF3B82F6) else Color(0xFF2563EB)
    val Blue700 get() = if (isDark) Color(0xFF60A5FA) else Color(0xFF1D4ED8)
    val Blue800 get() = if (isDark) Color(0xFF93C5FD) else Color(0xFF1E40AF)
    val Blue900 get() = if (isDark) Color(0xFFBFDBFE) else Color(0xFF1E3A8A)
    val Blue950 get() = if (isDark) Color(0xFFDBEAFE) else Color(0xFF172554)

    // ----------------- INDIGO -----------------
    val Indigo100 get() = if (isDark) Color(0xFF1E1B4B) else Color(0xFFE0E7FF)
    val Indigo200 get() = if (isDark) Color(0xFF312E81) else Color(0xFFC7D2FE)
    val Indigo300 get() = if (isDark) Color(0xFFA5B4FC) else Color(0xFFA5B4FC)
    val Indigo400 get() = if (isDark) Color(0xFF4338CA) else Color(0xFF818CF8)
    val Indigo500 get() = if (isDark) Color(0xFF4F46E5) else Color(0xFF6366F1)
    val Indigo600 get() = if (isDark) Color(0xFF6366F1) else Color(0xFF4F46E5)
    val Indigo700 get() = if (isDark) Color(0xFF818CF8) else Color(0xFF4338CA)
    val Indigo800 get() = if (isDark) Color(0xFFA5B4FC) else Color(0xFF3730A3)
    val Indigo900 get() = if (isDark) Color(0xFFC7D2FE) else Color(0xFF312E81)
    val Indigo950 get() = if (isDark) Color(0xFFE0E7FF) else Color(0xFF1E1B4B)

    // ----------------- FUCHSIA -----------------
    val Fuchsia100 get() = if (isDark) Color(0xFF500724) else Color(0xFFFCE7F3)
    val Fuchsia200 get() = if (isDark) Color(0xFF831843) else Color(0xFFFBCFE8)
    val Fuchsia300 get() = if (isDark) Color(0xFF9D174D) else Color(0xFFF9A8D4)
    val Fuchsia400 get() = if (isDark) Color(0xFFBE185D) else Color(0xFFF472B6)
    val Fuchsia500 get() = if (isDark) Color(0xFFDB2777) else Color(0xFFEC4899)
    val Fuchsia600 get() = if (isDark) Color(0xFFEC4899) else Color(0xFFDB2777)
    val Fuchsia700 get() = if (isDark) Color(0xFFF472B6) else Color(0xFFBE185D)
    val Fuchsia800 get() = if (isDark) Color(0xFFF9A8D4) else Color(0xFF9D174D)
    val Fuchsia900 get() = if (isDark) Color(0xFFFBCFE8) else Color(0xFF831843)
    val Fuchsia950 get() = if (isDark) Color(0xFFFCE7F3) else Color(0xFF500724)

    // ----------------- RED -----------------
    val Red50 get() = if (isDark) Color(0xFFFEF2F2) else Color(0xFFFEF2F2)
    val Red100 get() = if (isDark) Color(0xFF450A0A) else Color(0xFFFEE2E2)
    val Red200 get() = if (isDark) Color(0xFFFECACA) else Color(0xFFFECACA)
    val Red300 get() = if (isDark) Color(0xFF991B1B) else Color(0xFFFCA5A5)
    val Red400 get() = if (isDark) Color(0xFFB91C1C) else Color(0xFFF87171)
    val Red500 get() = if (isDark) Color(0xFFDC2626) else Color(0xFFEF4444)
    val Red600 get() = if (isDark) Color(0xFFDC2626) else Color(0xFFDC2626)
    val Red700 get() = if (isDark) Color(0xFFB91C1C) else Color(0xFFB91C1C)
    val Red800 get() = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
    val Red900 get() = if (isDark) Color(0xFFFECACA) else Color(0xFF7F1D1D)
    val Red950 get() = if (isDark) Color(0xFFFEE2E2) else Color(0xFF450A0A)

    // ----------------- ORANGE -----------------
    val Orange100 get() = if (isDark) Color(0xFF431407) else Color(0xFFFFEDD5)
    val Orange200 get() = if (isDark) Color(0xFF7C2D12) else Color(0xFFFED7AA)
    val Orange300 get() = if (isDark) Color(0xFF9A3412) else Color(0xFFFDBA74)
    val Orange400 get() = if (isDark) Color(0xFFC2410C) else Color(0xFFFB923C)
    val Orange500 get() = if (isDark) Color(0xFFEA580C) else Color(0xFFF97316)
    val Orange600 get() = if (isDark) Color(0xFFF97316) else Color(0xFFEA580C)
    val Orange700 get() = if (isDark) Color(0xFFFB923C) else Color(0xFFC2410C)
    val Orange800 get() = if (isDark) Color(0xFFFDBA74) else Color(0xFF9A3412)
    val Orange900 get() = if (isDark) Color(0xFFFED7AA) else Color(0xFF7C2D12)
    val Orange950 get() = if (isDark) Color(0xFFFFEDD5) else Color(0xFF431407)

    // ----------------- YELLOW -----------------
    val Yellow100 get() = if (isDark) Color(0xFF422006) else Color(0xFFFEF9C3)
    val Yellow200 get() = if (isDark) Color(0xFF713F12) else Color(0xFFFEF08A)
    val Yellow300 get() = if (isDark) Color(0xFF854D0E) else Color(0xFFFDE047)
    val Yellow400 get() = if (isDark) Color(0xFFA16207) else Color(0xFFFACC15)
    val Yellow500 get() = if (isDark) Color(0xFFCA8A04) else Color(0xFFEAB308)
    val Yellow600 get() = if (isDark) Color(0xFFEAB308) else Color(0xFFCA8A04)
    val Yellow700 get() = if (isDark) Color(0xFFFACC15) else Color(0xFFA16207)
    val Yellow800 get() = if (isDark) Color(0xFFFDE047) else Color(0xFF854D0E)
    val Yellow900 get() = if (isDark) Color(0xFFFEF08A) else Color(0xFF713F12)
    val Yellow950 get() = if (isDark) Color(0xFFFEF9C3) else Color(0xFF422006)
    // ----------------- NEUTRAL -----------------
    val Neutral50 get() = if (isDark) Color(0xFF26394B) else Color(0xFFF9FBFE)
    val Neutral100 get() = if (isDark) Color(0xFF1B2D3E) else Color(0xFFF0F5FA)
    val Neutral200 get() = if (isDark) Color(0xFF344B60) else Color(0xFFE3EBF3)
    val Neutral300 get() = if (isDark) Color(0xFF42596F) else Color(0xFFD2DEEA)
    val Neutral400 get() = if (isDark) Color(0xFF758A9E) else Color(0xFF8C9FB1)
    val Neutral500 get() = if (isDark) Color(0xFF9BAFC1) else Color(0xFF687D90)
    val Neutral600 get() = if (isDark) Color(0xFFB2C3D4) else Color(0xFF52677B)
    val Neutral700 get() = if (isDark) Color(0xFFC6D5E3) else Color(0xFF3C536A)
    val Neutral800 get() = if (isDark) Color(0xFFDFE9F3) else Color(0xFF273F55)
    val Neutral900 get() = if (isDark) Color(0xFFEDF4FB) else Color(0xFF172F46)
    val Neutral950 get() = if (isDark) Color(0xFFF4F8FC) else Color(0xFF102235)

    val NeutralTers50 get() = if  (!isDark) Color(0xFF3F3F3F) else Color(0xFFFFFFFF)

    // ----------------- NAVIGATION MANIFEST -----------------
    val NavSheetBackground get() = Neutral100
    val NavCardBackground get() = ControlSurface
    val NavBottomBarBackground get() = ControlSurface
    val NavAccent get() = Primary500
    val NavOnAccent get() = Color.White
    val NavSuccess get() = if (isDark) Color(0xFF30D158) else Color(0xFF34C759)
    val NavActiveRowBackground get() = Primary100
    val NavTextPrimary get() = ControlForeground
    val NavTextSecondary get() = Neutral600
    val NavDivider get() = ControlBorder
    val NavIconOutline get() = Neutral500
    val NavCloseBackground get() = if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val NavSpeedBackground get() = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val NavSpeedText get() = if (isDark) Color(0xFFFFFFFF) else Color(0xFF1C1C1E)
    val NavSpeeding get() = if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val NavSpeedLimitFill get() = Color(0xFFFFFFFF)
    val NavSpeedLimitRing get() = Color(0xFFE53935)
    val NavSpeedLimitText get() = Color(0xFF111111)
}
