package ci553.happyshop.client.customer;

import ci553.happyshop.catalogue.Product;
import ci553.happyshop.utility.UIStyle;
import ci553.happyshop.utility.WinPosManager;
import ci553.happyshop.utility.WindowBounds;
import ci553.happyshop.utility.ExperienceSettingsDialog;
import ci553.happyshop.utility.Soundscape;
import ci553.happyshop.utility.ThemeManager;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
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
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.stage.Stage;
import javafx.util.Duration;

/** JavaFX customer screen. Model changes arrive as observable state snapshots. */
public class CustomerView {
    public CustomerController cusController;

    private final int width = UIStyle.customerWinWidth;
    private final int height = UIStyle.customerWinHeight;
    private final int columnWidth = width / 2 - 10;
    private HBox root;
    private VBox trolleyPage;
    private VBox receiptPage;
    private TextField tfId;
    private TextField tfKeyword;
    private ImageView ivProduct;
    private Label lbProductText;
    private Label lbReservationText;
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

    public void start(Stage window) {
        VBox searchPage = createSearchPage();
        trolleyPage = createTrolleyPage();
        receiptPage = createReceiptPage();

        Line divider = new Line(0, 0, 0, height);
        divider.setStrokeWidth(4);
        divider.setStroke(Color.PINK);
        VBox dividerBox = new VBox(divider);
        dividerBox.setPrefWidth(4);
        dividerBox.setAlignment(Pos.CENTER);

        root = new HBox(10, searchPage, dividerBox, trolleyPage);
        root.setAlignment(Pos.CENTER);
        root.setStyle(UIStyle.rootStyleGreen);

        window.setScene(new Scene(root, width, height));
        ThemeManager.register(window.getScene());
        window.setTitle("HappyShop Customer — " + customerDisplayName);
        WinPosManager.registerWindow(window, width, height);
        window.show();
        viewWindow = window;
    }

    public void setLogoutAction(Runnable logoutAction) {
        this.logoutAction = logoutAction == null ? () -> { } : logoutAction;
    }

    public void setCustomerDisplayName(String customerDisplayName) {
        this.customerDisplayName = customerDisplayName == null || customerDisplayName.isBlank()
                ? "Customer" : customerDisplayName;
    }

    private VBox createSearchPage() {
        Label title = new Label("Browse & Search");
        title.setStyle(UIStyle.labelTitleStyle);
        tfId = new TextField();
        tfId.setPromptText("Product ID (e.g. 0001)");
        tfKeyword = new TextField();
        tfKeyword.setPromptText("Or search by keyword");
        Button search = new Button("Search");
        search.setOnAction(event -> cusController.search(tfId.getText(), tfKeyword.getText()));
        Button add = new Button("Add to Trolley");
        add.setOnAction(event -> {
            showRightPage(trolleyPage);
            cusController.doAction("Add to Trolley");
        });

        searchList = new ListView<>(searchItems);
        searchList.setPrefHeight(90);
        searchList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Product product, boolean empty) {
                super.updateItem(product, empty);
                setText(empty || product == null ? null : product.getProductId() + "  " +
                        product.getProductDescription() + "  £" + String.format("%.2f", product.getUnitPrice()));
            }
        });
        searchList.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, product) ->
                cusController.selectProduct(product));

        ivProduct = new ImageView();
        ivProduct.setFitWidth(52);
        ivProduct.setFitHeight(52);
        ivProduct.setPreserveRatio(true);
        lbProductText = new Label("Search for a product to begin.");
        lbProductText.setWrapText(true);
        lbProductText.setStyle(UIStyle.labelMulLineStyle);
        HBox preview = new HBox(6, ivProduct, lbProductText);
        preview.setAlignment(Pos.CENTER_LEFT);

        VBox page = new VBox(8, title, tfId, tfKeyword, new HBox(6, search, add), searchList, preview);
        page.setPrefWidth(columnWidth);
        page.setAlignment(Pos.TOP_CENTER);
        page.setStyle("-fx-padding: 10px;");
        return page;
    }

    private VBox createTrolleyPage() {
        Label title = new Label("Trolley");
        title.setStyle(UIStyle.labelTitleStyle);
        trolleyList = new ListView<>(trolleyItems);
        trolleyList.setPrefHeight(150);
        trolleyList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Product product, boolean empty) {
                super.updateItem(product, empty);
                if (empty || product == null) {
                    setGraphic(null);
                    return;
                }
                Label description = new Label(String.format("%s %s\n£%.2f × %d",
                        product.getProductId(), product.getProductDescription(),
                        product.getUnitPrice(), product.getOrderedQuantity()));
                description.setWrapText(true);
                Button minus = new Button("−");
                Button plus = new Button("+");
                Button remove = new Button("Remove");
                minus.setOnAction(event -> cusController.changeQuantity(product.getProductId(), -1));
                plus.setOnAction(event -> cusController.changeQuantity(product.getProductId(), 1));
                remove.setOnAction(event -> cusController.removeProduct(product.getProductId()));
                HBox row = new HBox(4, description, minus, plus, remove);
                row.setAlignment(Pos.CENTER_LEFT);
                setGraphic(row);
            }
        });

        lbReservationText = new Label();
        lbReservationText.setWrapText(true);
        paymentMode = new ComboBox<>();
        paymentMode.getItems().addAll("DEMO_APPROVED", "DEMO_DECLINED");
        paymentMode.setValue("DEMO_APPROVED");
        Button reserve = new Button("Reserve 10 min");
        reserve.setOnAction(event -> cusController.reserveTrolley());
        Button cancel = new Button("Clear");
        cancel.setOnAction(this::buttonClicked);
        Button checkout = new Button("Pay & Check Out");
        checkout.setOnAction(event -> cusController.checkout(paymentMode.getValue()));
        Button signOut = new Button("Sign out");
        signOut.setOnAction(event -> logoutAction.run());
        Button settings = new Button("Settings");
        settings.setOnAction(event -> ExperienceSettingsDialog.show(viewWindow));

        VBox page = new VBox(7, title, trolleyList, lbReservationText, paymentMode,
                new HBox(4, reserve, cancel, checkout, settings, signOut));
        page.setPrefWidth(columnWidth);
        page.setAlignment(Pos.TOP_CENTER);
        page.setStyle("-fx-padding: 10px;");
        return page;
    }

    private VBox createReceiptPage() {
        Label title = new Label("Receipt");
        title.setStyle(UIStyle.labelTitleStyle);
        taReceipt = new TextArea();
        taReceipt.setEditable(false);
        taReceipt.setPrefSize(columnWidth, height - 60);
        Button close = new Button("Back to Trolley");
        close.setOnAction(event -> {
            cusController.doAction("OK & Close");
            showRightPage(trolleyPage);
        });
        VBox page = new VBox(8, title, taReceipt, close);
        page.setPrefWidth(columnWidth);
        page.setAlignment(Pos.TOP_CENTER);
        page.setStyle(UIStyle.rootStyleYellow);
        return page;
    }

    private void buttonClicked(ActionEvent event) {
        Button button = (Button) event.getSource();
        cusController.doAction(button.getText().equals("Clear") ? "Cancel" : button.getText());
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
        if (!searchItems.equals(state.searchResults())) {
            searchItems.setAll(state.searchResults());
        }
        trolleyItems.setAll(state.trolley());
        lbReservationText.setText(state.reservationMessage());
        taReceipt.setText(state.receipt());
        if (!state.receipt().isEmpty()) {
            showRightPage(receiptPage);
        }
        FadeTransition fade = new FadeTransition(Duration.millis(180), searchList);
        fade.setFromValue(0.55);
        fade.setToValue(1.0);
        fade.play();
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
