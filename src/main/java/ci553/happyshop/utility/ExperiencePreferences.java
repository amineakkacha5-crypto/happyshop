package ci553.happyshop.utility;

import java.util.prefs.Preferences;

/** Small persistent preferences shared by all HappyShop windows. */
public final class ExperiencePreferences {
    private static final Preferences PREFERENCES = Preferences.userNodeForPackage(ExperiencePreferences.class);

    private ExperiencePreferences() {}

    public static ThemeManager.Theme theme() {
        try {
            return ThemeManager.Theme.valueOf(PREFERENCES.get("theme", ThemeManager.Theme.LIGHT.name()));
        } catch (IllegalArgumentException e) {
            return ThemeManager.Theme.LIGHT;
        }
    }

    public static void setTheme(ThemeManager.Theme theme) {
        PREFERENCES.put("theme", theme.name());
    }

    public static boolean musicEnabled() {
        return PREFERENCES.getBoolean("music", false);
    }

    public static void setMusicEnabled(boolean enabled) {
        PREFERENCES.putBoolean("music", enabled);
    }

    public static boolean soundsEnabled() {
        return PREFERENCES.getBoolean("sounds", false);
    }

    public static void setSoundsEnabled(boolean enabled) {
        PREFERENCES.putBoolean("sounds", enabled);
    }
}
