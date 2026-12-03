package ci553.happyshop.client.customer;

import ci553.happyshop.catalogue.PickupStore;
import ci553.happyshop.catalogue.Product;
import ci553.happyshop.utility.ExperienceSettingsDialog;
import ci553.happyshop.utility.Soundscape;
import ci553.happyshop.utility.ThemeManager;
import ci553.happyshop.utility.UIStyle;
import ci553.happyshop.utility.WinPosManager;
import ci553.happyshop.utility.WindowBounds;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

/** JavaFX customer screen with store availability and a persistent trolley. */
public class CustomerView {
    public CustomerController cusController;

    private final int width = UIStyle.customerWinWidth;
    private final int height = UIStyle.customerWinHeight;
    private final int columnWidth = width / 2 - 24;
    private HBox root;
    private VBox trolleyPage;
    private VBox receiptPage;
    private TextField searchField;
    private ComboBox<PickupStore> storePicker;
    private ImageView ivProduct;
    private Label lbProductText;
    private Label lbReservationText;
    private Label lbSubtotal;
    private Button addSelectedButton;
    private Button checkoutButton;
    private TextArea taReceipt;
    private ListView<Product> searchList;
    private ListView<Product> trolleyList;
    private ComboBox<String> paymentMode;
    private Stage viewWindow;
    private Runnable logoutAction = () -> { };
    private String customerDisplayName = "Customer";
    private String lastReceipt = "";
    private String lastReservationMessage = "";
    private final ObservableList<Product> searchItems = FXCollections.observableArrayList();
    private final ObservableList<Product> trolleyItems = FXCollections.observableArrayList();
    private boolean syncingStoreSelection;

    public void start(Stage window) {
        VBox searchPage = createSearchPage();
        trolleyPage = createTrolleyPage();
        receiptPage = createReceiptPage();

        Label welcome = new Label("Welcome, " + customerDisplayName + "  |  Choose a store, find items, then check out.");
        welcome.setStyle("-fx-font-size: 17px; -fx-font-weight: bold;");
        welcome.setWrapText(true);
        welcome.setPadding(new Insets(8, 12, 4, 12));

        Label storeLabel = new Label("Pickup store:");
        storeLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");
        storePicker = new ComboBox<>();
        storePicker.setPromptText("Choose a pickup store");
        storePicker.setMaxWidth(Double.MAX_VALUE);
        storePicker.setAccessibleHelp("Choose the branch where you will collect your order. Stock availability updates for this store.");
        storePicker.setTooltip(new Tooltip("Product availability and collection are for this store."));
        storePicker.valueProperty().addListener((obs, oldStore, newStore) -> {
            if (!syncingStoreSelection && newStore != null && !newStore.equals(oldStore)) {
                cusController.selectStore(newStore);
            }
        });
        HBox storeRow = new HBox(10, storeLabel, storePicker);
        storeRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(storePicker, Priority.ALWAYS);
        storeRow.setPadding(new Insets(0, 12, 8, 12));

        Label appTitle = new Label("HappyShop Click & Collect");
        appTitle.setStyle(UIStyle.labelTitleStyle + "-fx-font-size: 21px;");
        Button settings = new Button("Sound & appearance");
        settings.setOnAction(event -> ExperienceSettingsDialog.show(viewWindow));
        Button signOut = new Button("Sign out");
        signOut.setOnAction(event -> logoutAction.run());
        HBox titleBar = new HBox(appTitle, new javafx.scene.layout.Region(), settings, signOut);
        titleBar.setAlignment(Pos.CENTER_LEFT);
        titleBar.setSpacing(10);
        HBox.setHgrow(titleBar.getChildren().get(1), Priority.ALWAYS);
        titleBar.setPadding(new Insets(10, 12, 3, 12));

        root = new HBox(16, searchPage, trolleyPage);
        root.setPadding(new Insets(4, 12, 14, 12));
        root.setAlignment(Pos.TOP_CENTER);
        HBox.setHgrow(searchPage, Priority.ALWAYS);
        HBox.setHgrow(trolleyPage, Priority.ALWAYS);
        root.setStyle(UIStyle.rootStyleGreen);
        VBox shell = new VBox(4, titleBar, welcome, storeRow, root);
        VBox.setVgrow(root, Priority.ALWAYS);

        window.setScene(new Scene(shell, width, height));
        ThemeManager.register(window.getScene());
        window.setTitle("HappyShop Customer - " + customerDisplayName);
        WinPosManager.registerWindow(window, width, height);
        window.show();
        viewWindow = window;
        searchField.requestFocus();
    }

    public void setLogoutAction(Runnable logoutAction) {
        this.logoutAction = logoutAction == null ? () -> { } : logoutAction;
    }

    public void setCustomerDisplayName(String customerDisplayName) {
        this.customerDisplayName = customerDisplayName == null || customerDisplayName.isBlank()
                ? "Customer" : customerDisplayName;
    }

    private VBox createSearchPage() {
        Label title = new Label("1. Find products");
        title.setStyle(UIStyle.labelTitleStyle);
        Label hint = new Label("Search by product name or ID. Results show stock at your chosen store.");
        hint.setWrapText(true);
        searchField = new TextField();
        searchField.setPromptText("For example: toaster or 0003");
        searchField.setAccessibleHelp("Enter a product name, description, or product ID.");
        Button search = new Button("Search");
        search.setDefaultButton(true);
        search.setOnAction(event -> runSearch());
        searchField.setOnAction(event -> runSearch());
        HBox searchRow = new HBox(8, searchField, search);
        HBox.setHgrow(searchField, Priority.ALWAYS);

        searchList = new ListView<>(searchItems);
        searchList.setPrefHeight(255);
        searchList.setMinHeight(150);
        searchList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Product product, boolean empty) {
                super.updateItem(product, empty);
                if (empty || product == null) {
                    setText(null);
                    setAccessibleText(null);
                } else {
                    String stock = product.getStockQuantity() == 0 ? "Out of stock"
                            : product.getStockQuantity() + " available";
                    setText(String.format("%s  |  %s\n£%.2f each  |  %s", product.getProductId(),
                            product.getProductDescription(), product.getUnitPrice(), stock));
                    setAccessibleText(product.getProductDescription() + ", " + stock +
                            ", £" + String.format("%.2f", product.getUnitPrice()));
                }
            }
        });
        searchList.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, product) ->
                cusController.selectProduct(product));

        ivProduct = new ImageView();
        ivProduct.setFitWidth(94);
        ivProduct.setFitHeight(94);
        ivProduct.setPreserveRatio(true);
        lbProductText = new Label("Search for an item, then select it to see details.");
        lbProductText.setWrapText(true);
        lbProductText.setStyle(UIStyle.labelMulLineStyle);
        HBox preview = new HBox(12, ivProduct, lbProductText);
        preview.setAlignment(Pos.CENTER_LEFT);
        preview.setMinHeight(105);
        addSelectedButton = new Button("Add selected item to trolley");
        addSelectedButton.setMaxWidth(Double.MAX_VALUE);
        addSelectedButton.setDisable(true);
        addSelectedButton.setOnAction(event -> cusController.doAction("Add to Trolley"));

        VBox page = new VBox(10, title, hint, searchRow, searchList, preview, addSelectedButton);
        page.setPrefWidth(columnWidth);
        page.setMinWidth(320);
        page.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(searchList, Priority.ALWAYS);
        page.setStyle("-fx-padding: 12px; -fx-background-color: rgba(255,255,255,0.66); -fx-background-radius: 10px;");
        return page;
    }

    private VBox createTrolleyPage() {
        Label title = new Label("2. Your trolley");
        title.setStyle(UIStyle.labelTitleStyle);
        Label hint = new Label("Change quantities or remove items before checkout.");
        hint.setWrapText(true);
        trolleyList = new ListView<>(trolleyItems);
        trolleyList.setPrefHeight(300);
        trolleyList.setMinHeight(190);
        trolleyList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Product product, boolean empty) {
                super.updateItem(product, empty);
                if (empty || product == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label description = new Label(String.format("%s  %s\n£%.2f each", product.getProductId(),
                        product.getProductDescription(), product.getUnitPrice()));
                description.setWrapText(true);
                description.setMinWidth(120);
                HBox.setHgrow(description, Priority.ALWAYS);
                Button minus = new Button("−");
                minus.setAccessibleText("Remove one " + product.getProductDescription());
                minus.setTooltip(new Tooltip("Remove one item"));
                Button plus = new Button("+");
                plus.setAccessibleText("Add one " + product.getProductDescription());
                plus.setTooltip(new Tooltip("Add one item"));
                plus.setDisable(product.getOrderedQuantity() >= product.getStockQuantity());
                Label quantity = new Label("" + product.getOrderedQuantity());
                quantity.setMinWidth(24);
                quantity.setAlignment(Pos.CENTER);
                Button remove = new Button("Remove");
                remove.setAccessibleText("Remove " + product.getProductDescription() + " from trolley");
                minus.setOnAction(event -> cusController.changeQuantity(product.getProductId(), -1));
                plus.setOnAction(event -> cusController.changeQuantity(product.getProductId(), 1));
                remove.setOnAction(event -> cusController.removeProduct(product.getProductId()));
                HBox row = new HBox(6, description, minus, quantity, plus, remove);
                row.setAlignment(Pos.CENTER_LEFT);
                setGraphic(row);
            }
        });

        lbSubtotal = new Label("Subtotal: £0.00");
        lbSubtotal.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        lbReservationText = new Label("Stock is checked and held for 10 minutes when you check out.");
        lbReservationText.setWrapText(true);
        paymentMode = new ComboBox<>();
        paymentMode.getItems().addAll("Approve demo payment", "Decline demo payment");
        paymentMode.setValue("Approve demo payment");
        paymentMode.setMaxWidth(Double.MAX_VALUE);
        paymentMode.setAccessibleHelp("This coursework application uses simulated payments only. No card details are requested.");
        Label paymentLabel = new Label("Payment demo (no real payment):");
        Button clear = new Button("Clear trolley");
        clear.setOnAction(event -> cusController.doAction("Cancel"));
        checkoutButton = new Button("Pay & place pickup order");
        checkoutButton.setDefaultButton(true);
        checkoutButton.setMaxWidth(Double.MAX_VALUE);
        checkoutButton.setDisable(true);
        checkoutButton.setOnAction(event -> cusController.checkout(
                "Approve demo payment".equals(paymentMode.getValue()) ? "DEMO_APPROVED" : "DEMO_DECLINED"));
        VBox buttons = new VBox(8, checkoutButton, clear);
        VBox page = new VBox(10, title, hint, trolleyList, lbSubtotal, lbReservationText,
                paymentLabel, paymentMode, buttons);
        page.setPrefWidth(columnWidth);
        page.setMinWidth(320);
        page.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(trolleyList, Priority.ALWAYS);
        page.setStyle("-fx-padding: 12px; -fx-background-color: rgba(255,255,255,0.66); -fx-background-radius: 10px;");
        return page;
    }

    private VBox createReceiptPage() {
        Label title = new Label("Your pickup order");
        title.setStyle(UIStyle.labelTitleStyle);
        Label hint = new Label("Keep your collection reference. Staff will ask for it when you arrive.");
        hint.setWrapText(true);
        taReceipt = new TextArea();
        taReceipt.setEditable(false);
        taReceipt.setWrapText(true);
        taReceipt.setAccessibleHelp("Order receipt and collection reference");
        VBox.setVgrow(taReceipt, Priority.ALWAYS);
        Button close = new Button("Continue shopping");
        close.setOnAction(event -> {
            cusController.doAction("OK & Close");
            showRightPage(trolleyPage);
        });
        VBox page = new VBox(10, title, hint, taReceipt, close);
        page.setPrefWidth(columnWidth);
        page.setAlignment(Pos.TOP_LEFT);
        page.setStyle("-fx-padding: 12px; -fx-background-color: rgba(255,255,255,0.75); -fx-background-radius: 10px;");
        return page;
    }

    private void runSearch() {
        cusController.search(searchField.getText(), "");
    }

    public void update(CustomerModel.ViewState state) {
        if ((!state.receipt().isEmpty() && !state.receipt().equals(lastReceipt)) ||
                (!state.reservationMessage().isEmpty() && !state.reservationMessage().equals(lastReservationMessage))) {
            Soundscape.notification();
        }
        lastReceipt = state.receipt();
        lastReservationMessage = state.reservationMessage();
        Image image;
        try {
            image = new Image(state.imageUrl(), true);
            image.errorProperty().addListener((obs, oldValue, failed) -> {
                if (failed) ivProduct.setImage(resourceImage("/imageHolder.jpg"));
            });
        } catch (IllegalArgumentException e) {
            image = resourceImage("/imageHolder.jpg");
        }
        ivProduct.setImage(image);
        lbProductText.setText(state.productMessage());
        if (!searchItems.equals(state.searchResults())) searchItems.setAll(state.searchResults());
        trolleyItems.setAll(state.trolley());
        if (lbSubtotal != null) lbSubtotal.setText(String.format("Subtotal: £%.2f", subtotal(state.trolley())));
        if (addSelectedButton != null) addSelectedButton.setDisable(!state.canAddSelectedProduct());
        if (checkoutButton != null) checkoutButton.setDisable(!state.canCheckout());
        lbReservationText.setText(state.reservationMessage().isBlank()
                ? "Stock is checked and held for 10 minutes when you check out."
                : state.reservationMessage());
        taReceipt.setText(state.receipt());
        if (storePicker != null) {
            storePicker.getItems().setAll(state.pickupStores());
            syncingStoreSelection = true;
            storePicker.setValue(state.selectedStore());
            syncingStoreSelection = false;
            storePicker.setDisable(state.pickupStores().isEmpty());
        }
        if (!state.receipt().isEmpty()) showRightPage(receiptPage);
        FadeTransition fade = new FadeTransition(Duration.millis(180), searchList);
        fade.setFromValue(0.65);
        fade.setToValue(1.0);
        fade.play();
    }

    private static double subtotal(java.util.List<Product> products) {
        return products.stream().mapToDouble(product -> product.getUnitPrice() * product.getOrderedQuantity()).sum();
    }

    /** Compatibility overload for older coursework exercises. */
    public void update(String image, String productText, String trolley, String receipt) {
        lbProductText.setText(productText);
        taReceipt.setText(receipt);
        if (!receipt.isEmpty()) showRightPage(receiptPage);
    }

    private static Image resourceImage(String name) {
        return new Image(CustomerView.class.getResource(name).toExternalForm());
    }

    private void showRightPage(Node page) {
        int last = root.getChildren().size() - 1;
        if (last >= 0) root.getChildren().set(last, page);
    }

    WindowBounds getWindowBounds() {
        return new WindowBounds(viewWindow.getX(), viewWindow.getY(),
                viewWindow.getWidth(), viewWindow.getHeight());
    }
}
