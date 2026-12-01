package ci553.happyshop.utility;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.Region;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Applies a selected colour palette to every open HappyShop scene. */
public final class ThemeManager {
    public enum Theme { LIGHT, DARK, COLOURFUL }

    private record Palette(String root, String surface, String input, String button,
                           String foreground, String muted, String accent, String border) {}

    private static final Map<Node, String> ORIGINAL_STYLES = new WeakHashMap<>();
    private static final Set<Scene> SCENES = Collections.newSetFromMap(new WeakHashMap<>());
    private static Theme currentTheme = ExperiencePreferences.theme();
    private static final Pattern COLOR_PROPERTY = Pattern.compile("(-fx-(?:background-color|control-inner-background|text-fill|prompt-text-fill|border-color)\\s*:\\s*)([^;]+)", Pattern.CASE_INSENSITIVE);

    private ThemeManager() {}

    public static Theme currentTheme() {
        return currentTheme;
    }

    public static void register(Scene scene) {
        if (scene == null || scene.getRoot() == null) return;
        SCENES.add(scene);
        String stylesheet = ThemeManager.class.getResource("/themes.css").toExternalForm();
        if (!scene.getStylesheets().contains(stylesheet)) scene.getStylesheets().add(stylesheet);
        apply(scene);
        Soundscape.restorePreferences();
        scene.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            if (event.getSource() instanceof ButtonBase) Soundscape.buttonClick();
        });
    }

    /** Applies immediately to open windows and stores the choice for future windows. */
    public static void setTheme(Theme theme) {
        if (theme == null) return;
        currentTheme = theme;
        ExperiencePreferences.setTheme(theme);
        for (Scene scene : SCENES) apply(scene);
    }

    private static void apply(Scene scene) {
        if (scene == null || scene.getRoot() == null) return;
        Theme theme = currentTheme;
        Parent root = scene.getRoot();
        root.getStyleClass().removeIf(name -> name.startsWith("happyshop-theme-"));
        root.getStyleClass().add("happyshop-theme-" + theme.name().toLowerCase());
        applyNode(root, root, palette(theme));
    }

    private static void applyNode(Node node, Parent root, Palette palette) {
        String original = ORIGINAL_STYLES.computeIfAbsent(node, Node::getStyle);
        if (original == null) original = "";

        String background = node == root ? palette.root
                : node instanceof TextInputControl || node instanceof ComboBoxBase<?> || node instanceof ListView<?> ? palette.input
                : node instanceof ButtonBase ? palette.button
                : palette.surface;
        String themed = replaceColorProperties(original, node, palette, background);

        if (node instanceof TextInputControl) {
            themed += "-fx-control-inner-background: " + palette.input + "; -fx-text-fill: " + palette.foreground + "; -fx-prompt-text-fill: " + palette.muted + ";";
        } else if (node instanceof ComboBoxBase<?> || node instanceof ListView<?>) {
            themed += "-fx-control-inner-background: " + palette.input + "; -fx-text-fill: " + palette.foreground + ";";
        }
        node.setStyle(themed);

        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) applyNode(child, root, palette);
        }
    }

    private static String replaceColorProperties(String style, Node node, Palette palette, String background) {
        Matcher matcher = COLOR_PROPERTY.matcher(style);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String property = matcher.group(1).toLowerCase();
            String originalValue = matcher.group(2).trim().toLowerCase();
            String value;
            if (property.contains("text-fill") || property.contains("prompt-text-fill")) {
                if (node instanceof Labeled && originalValue.contains("purple")) value = palette.accent;
                else if (originalValue.contains("red")) value = "#d74b55";
                else if (originalValue.contains("green")) value = "#258b63";
                else value = palette.foreground;
            } else if (property.contains("border-color")) {
                value = palette.border;
            } else if (property.contains("control-inner-background")) {
                value = palette.input;
            } else if (node instanceof ButtonBase && (originalValue.contains("green") ||
                    originalValue.contains("blue") || originalValue.contains("purple"))) {
                value = palette.accent;
            } else {
                value = background;
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group(1) + value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static Palette palette(Theme theme) {
        return switch (theme) {
            case LIGHT -> new Palette("#f1f4f8", "#ffffff", "#ffffff", "#e5eaf1",
                    "#202633", "#667085", "#315f9b", "#c8d0dc");
            case DARK -> new Palette("#171a21", "#242a35", "#202630", "#343d4d",
                    "#f2f4f7", "#aeb8c7", "#6ca6ff", "#465164");
            case COLOURFUL -> new Palette("#fff0f7", "#fff9fc", "#ffffff", "#f5cfe2",
                    "#3e2335", "#805d73", "#b92e79", "#e4a9c9");
        };
    }
}
