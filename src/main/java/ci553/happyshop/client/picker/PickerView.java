package ci553.happyshop.client.picker;

import ci553.happyshop.utility.UIStyle;
import ci553.happyshop.utility.WinPosManager;
import ci553.happyshop.utility.ExperienceSettingsDialog;
import ci553.happyshop.utility.Soundscape;
import ci553.happyshop.utility.ThemeManager;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.scene.layout.HBox;

/**
 * The Order Picker window is for staff to prepare customer's order.
 * It contains two root views:
 * 1. vbOrderMapRoot - the default view, displaying available orders awaiting assignment.
 * 2. vbOrderDetailRoot - displayed once this picker is assigned an order, allowing them to view
 *    and prepare the order.
 *
 * The window initially shows the orderMapRoot.
 * Once an order is assigned to this picker,the view switches to orderDetailRoot.
 * The view switches to orderMapRoot for the next task after the order is prepared and collected by customer.
 */

public class PickerView  {
    public PickerController pickerController;
    private Runnable logoutAction = () -> { };

    private final int WIDTH = UIStyle.pickerWinWidth;
    private final int HEIGHT = UIStyle.pickerWinHeight;

    private Scene scene;
    private VBox vbOrderMapRoot;
    private VBox vbOrderDetailRoot;
    private String lastOrderDetailText = "";

    //Three UI controls need updating when program going on
    private TextArea taOrderMap = new TextArea();
          // TextArea for displaying a list of orders and their states(orderId → state)
    private TextArea taOrderDetail = new TextArea();
        // TextArea for displaying detailed information about an order after it is assigned to this picker.
    private Label laOrderDetailRootTitle;
       // Label used as the title for the Order Detail root.
       // Reminds the picker not to close the window if the order hasn't been collected by the customer.

    public void start(Stage window) {
        vbOrderMapRoot = createOrderMapRoot();
        vbOrderDetailRoot = createOrderDetailRoot();
        scene = new Scene(vbOrderMapRoot, WIDTH, HEIGHT);
        window.setScene(scene);
        ThemeManager.register(scene);
        window.setTitle("🛒 HappyShop Order Picker");
        WinPosManager.registerWindow(window,WIDTH,HEIGHT); //calculate position x and y for this window
        window.show();

        // Set the window close request to prevent closing if the order is not collected
        window.setOnCloseRequest(event -> {
            if (!taOrderDetail.getText().equals("")) {
                event.consume(); // Prevent window from closing
                laOrderDetailRootTitle.setText("Pls complete the order before closing.");
            }
        });
    }

    public void setLogoutAction(Runnable logoutAction) {
        this.logoutAction = logoutAction == null ? () -> { } : logoutAction;
    }

    private VBox createOrderMapRoot() {
        Label laOrderMapRootTitle = new Label("Orders Waiting for Processing");
        laOrderMapRootTitle.setStyle(UIStyle.labelTitleStyle);

        taOrderMap.setEditable(false);
        taOrderMap.setPrefSize(WIDTH, HEIGHT - 100);
        taOrderMap.setStyle(UIStyle.textFieldStyle);

        Button btnPickNextOrder = new Button("Pick Next Order");
        btnPickNextOrder.setOnAction(this::buttonClicked);
        btnPickNextOrder.setStyle(UIStyle.buttonStyle);

        Button signOut = new Button("Sign out");
        signOut.setOnAction(event -> logoutAction.run());
        Button settings = new Button("Settings");
        settings.setOnAction(event -> ExperienceSettingsDialog.show(scene.getWindow()));
        HBox actions = new HBox(10, btnPickNextOrder, settings, signOut);
        actions.setAlignment(Pos.CENTER);
        VBox vbOrdersListRoot = new VBox(15, laOrderMapRootTitle, taOrderMap, actions);
        vbOrdersListRoot.setAlignment(Pos.TOP_CENTER);
        vbOrdersListRoot.setStyle(UIStyle.rootStyleYellow);

        return vbOrdersListRoot;
    }

    private VBox createOrderDetailRoot() {
        laOrderDetailRootTitle = new Label("Progressing Order Details");
        laOrderDetailRootTitle.setStyle(UIStyle.labelTitleStyle);

        taOrderDetail.setEditable(false);
        taOrderDetail.setPrefSize(WIDTH, HEIGHT - 100);
        taOrderDetail.setStyle(UIStyle.textFieldStyle);

        Button btnCollected = new Button("Customer Collected");
        btnCollected.setOnAction(this::buttonClicked);
        btnCollected.setStyle(UIStyle.buttonStyle);

        VBox vbOrderDetailsRoot = new VBox(15, laOrderDetailRootTitle, taOrderDetail, btnCollected);
        vbOrderDetailsRoot.setAlignment(Pos.TOP_CENTER);
        vbOrderDetailsRoot.setStyle(UIStyle.rootStyleBlue);

        return vbOrderDetailsRoot;
    }


    private void buttonClicked(ActionEvent event) {
        Button button = (Button) event.getSource();
        String btnText = button.getText();
        // Based on the button's text, performs the appropriate action and switches the displayed root.
        switch (btnText) {
            case "Pick Next Order":
                scene.setRoot(vbOrderDetailRoot); // switch to OrderDetailRoot
                pickerController.doPickNextOrder();
                break;
            case "Customer Collected":
                pickerController.doCollected();
                scene.setRoot(vbOrderMapRoot); // switch back to orderMapRoot
                break;
        }
    }

    public void update(String orderMapText, String orderDetailText) {
        if (!orderDetailText.isEmpty() && !orderDetailText.equals(lastOrderDetailText)) {
            Soundscape.notification();
        }
        lastOrderDetailText = orderDetailText;
        taOrderMap.setText(orderMapText);
        taOrderDetail.setText(orderDetailText);
        laOrderDetailRootTitle.setText("Progressing Order Details");
    }
}
