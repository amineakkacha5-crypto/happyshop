package ci553.happyshop.utility;

import javafx.geometry.Insets;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.util.Optional;

/** Shared preferences dialog available from the welcome screen and client windows. */
public final class ExperienceSettingsDialog {
    private ExperienceSettingsDialog() {}

    public static void show(Window owner) {
        ThemeManager.Theme startingTheme = ThemeManager.currentTheme();
        Dialog<ButtonType> dialog = new Dialog<>();
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("Sound and appearance");
        dialog.setHeaderText("Personalize HappyShop");
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.APPLY, ButtonType.CANCEL);

        ComboBox<ThemeManager.Theme> theme = new ComboBox<>();
        theme.getItems().setAll(ThemeManager.Theme.values());
        theme.setValue(startingTheme);
        theme.setConverter(new StringConverter<>() {
            @Override
            public String toString(ThemeManager.Theme value) {
                return switch (value) {
                    case LIGHT -> "Light";
                    case DARK -> "Dark";
                    case COLOURFUL -> "Colourful";
                };
            }

            @Override
            public ThemeManager.Theme fromString(String value) {
                return ThemeManager.Theme.valueOf(value.toUpperCase());
            }
        });
        theme.setOnAction(event -> ThemeManager.setTheme(theme.getValue()));

        CheckBox music = new CheckBox("Play gentle ambient background music");
        music.setSelected(ExperiencePreferences.musicEnabled());
        CheckBox sounds = new CheckBox("Play button and notification sounds");
        sounds.setSelected(ExperiencePreferences.soundsEnabled());

        VBox content = new VBox(12, new Label("Interface theme"), theme, music, sounds);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.setOnShown(event -> ThemeManager.register(dialog.getDialogPane().getScene()));
        dialog.setOnHidden(event -> {
            Optional<ButtonType> result = dialog.getResult() == null
                    ? Optional.empty() : Optional.of(dialog.getResult());
            if (result.filter(ButtonType.APPLY::equals).isPresent()) {
                ThemeManager.setTheme(theme.getValue());
                Soundscape.setMusicEnabled(music.isSelected());
                Soundscape.setSoundsEnabled(sounds.isSelected());
            } else {
                ThemeManager.setTheme(startingTheme);
            }
        });
        dialog.showAndWait();
    }
}
