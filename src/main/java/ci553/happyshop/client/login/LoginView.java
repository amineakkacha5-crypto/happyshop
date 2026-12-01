package ci553.happyshop.client.login;

import ci553.happyshop.account.AccountUser;
import ci553.happyshop.account.LoginModel;
import ci553.happyshop.utility.UIStyle;
import ci553.happyshop.utility.ExperienceSettingsDialog;
import ci553.happyshop.utility.ThemeManager;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.function.Consumer;

/** Welcome, sign-in, and customer registration screens. */
public class LoginView {
    private enum FormMode { SIGN_IN, CUSTOMER_SIGN_UP, FIRST_MANAGER }

    private final LoginModel model;
    private final Consumer<AccountUser> onAuthenticated;
    private final VBox root = new VBox(12);
    private final TextField username = new TextField();
    private final PasswordField password = new PasswordField();
    private final PasswordField confirmPassword = new PasswordField();
    private final Label status = new Label();
    private final Label heading = new Label("HappyShop");
    private boolean firstManagerAvailable;
    private Stage stage;

    public LoginView(LoginModel model, Consumer<AccountUser> onAuthenticated) {
        this.model = model;
        this.onAuthenticated = onAuthenticated;
    }

    public void start(Stage stage) {
        this.stage = stage;
        heading.setStyle(UIStyle.labelTitleStyle);
        status.setWrapText(true);
        status.setStyle("-fx-text-fill: darkred;");
        username.setPromptText("Username");
        password.setPromptText("Password");
        confirmPassword.setPromptText("Confirm password");

        root.setAlignment(Pos.CENTER);
        root.setStyle(UIStyle.rootStyleBlue + "-fx-padding: 24px;");
        root.setPrefWidth(420);
        stage.setTitle("HappyShop");
        stage.setScene(new Scene(root, 420, 340));
        ThemeManager.register(stage.getScene());
        stage.show();

        model.addPropertyChangeListener(event -> {
            LoginModel.Result result = (LoginModel.Result) event.getNewValue();
            status.setText(result.message());
            if (result.user() != null) {
                onAuthenticated.accept(result.user());
            }
        });

        firstManagerAvailable = model.needsInitialManager();
        showWelcome();
    }

    private void showWelcome() {
        heading.setText("Welcome to HappyShop");
        Label description = new Label("Shop as a guest, sign in, or create a customer account.");
        description.setWrapText(true);

        Button guest = new Button("Continue as guest");
        guest.setMaxWidth(Double.MAX_VALUE);
        guest.setOnAction(event -> model.continueAsGuest());

        Button signIn = new Button("Sign in");
        signIn.setMaxWidth(Double.MAX_VALUE);
        signIn.setOnAction(event -> showForm(FormMode.SIGN_IN));

        Button createAccount = new Button("Create customer account");
        createAccount.setMaxWidth(Double.MAX_VALUE);
        createAccount.setOnAction(event -> showForm(FormMode.CUSTOMER_SIGN_UP));

        Button preferences = new Button("Sound & appearance");
        preferences.setMaxWidth(Double.MAX_VALUE);
        preferences.setOnAction(event -> ExperienceSettingsDialog.show(stage));

        root.getChildren().setAll(heading, description, guest, signIn, createAccount, preferences);
        if (firstManagerAvailable) {
            Button setupManager = new Button("Set up first manager account");
            setupManager.setMaxWidth(Double.MAX_VALUE);
            setupManager.setOnAction(event -> showForm(FormMode.FIRST_MANAGER));
            root.getChildren().add(setupManager);
        }
        root.getChildren().add(status);
    }

    private void showForm(FormMode mode) {
        username.clear();
        password.clear();
        confirmPassword.clear();
        status.setText("");

        String title = switch (mode) {
            case SIGN_IN -> "Sign in to your account";
            case CUSTOMER_SIGN_UP -> "Create a customer account";
            case FIRST_MANAGER -> "Set up the first manager";
        };
        username.setPromptText("Username (3–64 characters)");
        password.setPromptText("Password (at least 8 characters)");
        confirmPassword.setPromptText("Confirm password");

        Button submit = new Button(switch (mode) {
            case SIGN_IN -> "Sign in";
            case CUSTOMER_SIGN_UP -> "Create account";
            case FIRST_MANAGER -> "Create manager account";
        });
        submit.setStyle(UIStyle.blueFillBtnStyle);
        submit.setOnAction(event -> submit(mode));

        Button back = new Button("Back");
        back.setOnAction(event -> showWelcome());
        boolean needsConfirmation = mode != FormMode.SIGN_IN;

        root.getChildren().setAll(heading, new Label(title), username, password);
        if (needsConfirmation) root.getChildren().add(confirmPassword);
        root.getChildren().addAll(submit, back, status);
    }

    private void submit(FormMode mode) {
        if (mode != FormMode.SIGN_IN && !password.getText().equals(confirmPassword.getText())) {
            status.setText("The passwords do not match.");
            password.clear();
            confirmPassword.clear();
            return;
        }

        char[] suppliedPassword = password.getText().toCharArray();
        password.clear();
        confirmPassword.clear();
        switch (mode) {
            case SIGN_IN -> model.login(username.getText(), suppliedPassword);
            case CUSTOMER_SIGN_UP -> model.registerCustomer(username.getText(), suppliedPassword);
            case FIRST_MANAGER -> model.createInitialManager(username.getText(), suppliedPassword);
        }
    }
}
