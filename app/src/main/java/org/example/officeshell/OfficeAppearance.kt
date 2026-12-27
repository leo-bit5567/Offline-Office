package org.example.officeshell

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

enum class OfficeThemeMode(val label:Int) {
    SYSTEM(R.string.office_theme_system), LIGHT(R.string.office_theme_light), DARK(R.string.office_theme_dark)
}
data class OfficeAppearance(val theme:OfficeThemeMode=OfficeThemeMode.SYSTEM,
                            val amoled:Boolean=false, val dynamic:Boolean=true) {
    fun isDark(systemDark:Boolean) = when(theme){
        OfficeThemeMode.SYSTEM -> systemDark
        OfficeThemeMode.LIGHT -> false
        OfficeThemeMode.DARK -> true
    }
    fun colors(context:Context,systemDark:Boolean):ColorScheme {
        val dark=isDark(systemDark)
        val base=if(dynamic) {
            if(dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else if(dark) darkColorScheme(
            primary=Color(0xFFA9C7FF),onPrimary=Color(0xFF102C56),
            primaryContainer=Color(0xFF204471),onPrimaryContainer=Color(0xFFDDE8FF),
            secondary=Color(0xFFA8D7C4),onSecondary=Color(0xFF15372A),
            secondaryContainer=Color(0xFF254C3F),onSecondaryContainer=Color(0xFFCCF2E3),
            tertiary=Color(0xFFE1B9F3),onTertiary=Color(0xFF43264F),
            tertiaryContainer=Color(0xFF5D3D69),onTertiaryContainer=Color(0xFFF6DEFF),
            background=Color(0xFF111318),onBackground=Color(0xFFE4E6ED),
            surface=Color(0xFF111318),onSurface=Color(0xFFE4E6ED),
            onSurfaceVariant=Color(0xFFBFC5D0),outline=Color(0xFF9CA5B3),
            outlineVariant=Color(0xFF484F5C),
            surfaceContainerLowest=Color(0xFF0C0E12),surfaceContainerLow=Color(0xFF191C22),
            surfaceContainer=Color(0xFF21252D),surfaceContainerHigh=Color(0xFF292E37),surfaceContainerHighest=Color(0xFF333944)
        ) else lightColorScheme(
            primary=Color(0xFF315F9C),onPrimary=Color.White,
            primaryContainer=Color(0xFFDCE8FF),onPrimaryContainer=Color(0xFF162C4D),
            secondary=Color(0xFF356A55),onSecondary=Color.White,
            secondaryContainer=Color(0xFFD0EDE0),onSecondaryContainer=Color(0xFF16382A),
            tertiary=Color(0xFF775185),onTertiary=Color.White,
            tertiaryContainer=Color(0xFFF4E0FA),onTertiaryContainer=Color(0xFF4E2C59),
            background=Color(0xFFF8F9FD),onBackground=Color(0xFF161A22),
            surface=Color(0xFFF8F9FD),onSurface=Color(0xFF161A22),
            onSurfaceVariant=Color(0xFF495265),outline=Color(0xFF657083),outlineVariant=Color(0xFFC0C8D8),
            surfaceContainerLowest=Color.White,surfaceContainerLow=Color(0xFFF1F3F8),
            surfaceContainer=Color(0xFFE9EDF5),surfaceContainerHigh=Color(0xFFE1E6F0),surfaceContainerHighest=Color(0xFFD7DEEA)
        )
        // Only application chrome changes. A document's actual page and ink
        // colors are left to its renderer and never inverted or recolored.
        return if(dark && amoled) base.copy(
            background=Color.Black,surface=Color.Black,surfaceDim=Color.Black,
            surfaceBright=Color(0xFF2B2D32),surfaceContainerLowest=Color.Black,
            surfaceContainerLow=Color(0xFF101116),surfaceContainer=Color(0xFF191B20),
            surfaceContainerHigh=Color(0xFF23262C),surfaceContainerHighest=Color(0xFF2E313A)
        ) else base
    }
}

/** Preferences are a few primitive values, no file identities or content. */
internal class OfficeAppearanceStore(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("office_appearance_v1",Context.MODE_PRIVATE)
    fun load():OfficeAppearance = OfficeAppearance(
        theme=runCatching{OfficeThemeMode.valueOf(prefs.getString("theme","SYSTEM") ?: "SYSTEM")}.getOrDefault(OfficeThemeMode.SYSTEM),
        amoled=runCatching{prefs.getBoolean("amoled",false)}.getOrDefault(false),
        dynamic=runCatching{prefs.getBoolean("dynamic",true)}.getOrDefault(true)
    )
    fun save(value:OfficeAppearance) {
        prefs.edit().putString("theme",value.theme.name).putBoolean("amoled",value.amoled).putBoolean("dynamic",value.dynamic).apply()
    }
}
internal val OfficeTypography = Typography().let { defaults ->
    defaults.copy(
        headlineLarge=defaults.headlineLarge.copy(fontWeight=FontWeight.Bold),
        headlineMedium=defaults.headlineMedium.copy(fontWeight=FontWeight.Bold),
        headlineSmall=defaults.headlineSmall.copy(fontWeight=FontWeight.SemiBold),
        titleLarge=defaults.titleLarge.copy(fontWeight=FontWeight.SemiBold),
        titleMedium=defaults.titleMedium.copy(fontWeight=FontWeight.SemiBold),
        labelLarge=defaults.labelLarge.copy(fontWeight=FontWeight.SemiBold)
    )
}
