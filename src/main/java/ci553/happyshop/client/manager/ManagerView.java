package ci553.happyshop.client.manager;

import ci553.happyshop.account.AccountUser;
import ci553.happyshop.account.UserRepository;
import ci553.happyshop.account.UserRole;
import ci553.happyshop.collection.CollectionOrderInfo;
import ci553.happyshop.collection.CollectionOrderRepository;
import ci553.happyshop.orderManagement.OrderHub;
import ci553.happyshop.payment.PaymentRepository;
import ci553.happyshop.reservation.ReservationService;
import ci553.happyshop.storageAccess.DatabaseRW;
import ci553.happyshop.utility.UIStyle;
import ci553.happyshop.utility.ExperienceSettingsDialog;
import ci553.happyshop.utility.ThemeManager;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** Manager dashboard for staff accounts, sales, reservations, and staff clients. */
public class ManagerView {
    private final AccountUser manager;
    private final UserRepository users;
    private final DatabaseRW database;
    private final PaymentRepository payments;
    private final ReservationService reservations;
    private final CollectionOrderRepository collections = new CollectionOrderRepository();
    private final Runnable openWarehouse;
    private final Runnable openPicker;
    private final Runnable logout;

    private final Label status = new Label();
    private final Label summary = new Label();
    private final TextArea accountList = new TextArea();
    private final TextArea reservationList = new TextArea();
    private final TextArea collectionList = new TextArea();

    public ManagerView(AccountUser manager, UserRepository users, DatabaseRW database,
                       PaymentRepository payments, ReservationService reservations,
                       Runnable openWarehouse, Runnable openPicker, Runnable logout) {
        this.manager = manager;
        this.users = users;
        this.database = database;
        this.payments = payments;
        this.reservations = reservations;
        this.openWarehouse = openWarehouse;
        this.openPicker = openPicker;
        this.logout = logout;
    }

    public void start(Stage stage) {
        Label title = new Label("HappyShop Manager — " + manager.username());
        title.setStyle(UIStyle.labelTitleStyle);
        summary.setWrapText(true);

        TextField username = new TextField();
        username.setPromptText("New username");
        PasswordField password = new PasswordField();
        password.setPromptText("Temporary password (8+ chars)");
        ComboBox<UserRole> role = new ComboBox<>();
        role.getItems().setAll(UserRole.values());
        role.setValue(UserRole.CUSTOMER);
        Button addUser = new Button("Create account");
        addUser.setOnAction(event -> {
            char[] secret = password.getText().toCharArray();
            password.clear();
            try {
                users.createUser(username.getText(), secret, role.getValue());
                status.setText("Account created.");
                username.clear();
                refresh();
            } catch (RuntimeException e) {
                status.setText(e.getMessage());
            } finally {
                java.util.Arrays.fill(secret, '\0');
            }
        });

        accountList.setEditable(false);
        reservationList.setEditable(false);
        collectionList.setEditable(false);
        accountList.setPrefRowCount(6);
        reservationList.setPrefRowCount(6);
        collectionList.setPrefRowCount(7);
        TextField reference = new TextField();
        reference.setPromptText("Customer pickup reference");
        reference.setAccessibleHelp("Enter the collection reference from the customer's receipt.");
        Button completeCollection = new Button("Confirm handover");
        completeCollection.setOnAction(event -> {
            boolean collected = OrderHub.getOrderHub().markCollectedByReference(reference.getText());
            if (collected) {
                reference.clear();
                refresh();
                status.setText("Collection confirmed and order handed over.");
            } else {
                status.setText("Reference not ready, expired, or not found. Check it and try again.");
            }
        });
        Button refresh = new Button("Refresh dashboard");
        refresh.setOnAction(event -> refresh());
        Button warehouse = new Button("Warehouse client");
        warehouse.setOnAction(event -> openWarehouse.run());
        Button picker = new Button("Picker client");
        picker.setOnAction(event -> openPicker.run());
        Button signOut = new Button("Sign out");
        signOut.setOnAction(event -> logout.run());
        Button settings = new Button("Sound & appearance");
        settings.setOnAction(event -> ExperienceSettingsDialog.show(stage));

        VBox root = new VBox(9, title, summary,
                new Label("Create a staff or customer account"),
                new HBox(6, username, password, role, addUser),
                new Label("Active accounts"), accountList,
                new Label("Active stock reservations"), reservationList,
                new Label("Orders ready or waiting for collection (reference / pickup-by date)"), collectionList,
                new HBox(6, reference, completeCollection),
                new HBox(6, refresh, warehouse, picker, settings, signOut), status);
        HBox.setHgrow(reference, javafx.scene.layout.Priority.ALWAYS);
        root.setStyle(UIStyle.rootStyleGray + "-fx-padding: 16px;");
        root.setAlignment(Pos.TOP_CENTER);
        stage.setTitle("HappyShop Manager");
        stage.setScene(new Scene(root, 940, 900));
        ThemeManager.register(stage.getScene());
        stage.show();
        refresh();
    }

    private void refresh() {
        try {
            var products = database.searchProducts("");
            long lowStock = products.stream().filter(product -> product.getStockQuantity() < 10).count();
            summary.setText("Products: " + products.size() + "   Low stock (<10): " + lowStock +
                    "   Active orders: " + OrderHub.getOrderHub().getOrderMap().size() +
                    "   Approved demo sales: £" + payments.approvedTotal().toPlainString());

            StringBuilder accounts = new StringBuilder();
            users.listUsers().forEach(user -> accounts.append(user.username())
                    .append("  —  ").append(user.role()).append('\n'));
            accountList.setText(accounts.toString());

            StringBuilder held = new StringBuilder();
            reservations.listActive().forEach(item -> held.append(item.username()).append("  ")
                    .append(item.productId()).append(" × ").append(item.quantity())
                    .append("  until ").append(item.expiresAt()).append('\n'));
            reservationList.setText(held.toString().isEmpty() ? "No active reservations." : held.toString());
            StringBuilder pickups = new StringBuilder();
            for (CollectionOrderInfo item : collections.listOpen()) {
                pickups.append("Order ").append(item.orderId()).append("  |  ")
                        .append(item.storeName()).append("  |  ").append(item.status()).append("\n")
                        .append("Reference: ").append(item.collectionReference())
                        .append("  |  Collect by: ").append(item.collectBy().toLocalDate()).append("\n\n");
            }
            collectionList.setText(pickups.length() == 0 ? "No open pickup orders." : pickups.toString());
            status.setText("");
        } catch (RuntimeException e) {
            status.setText("Dashboard refresh failed: " + e.getMessage());
        }
    }
}
