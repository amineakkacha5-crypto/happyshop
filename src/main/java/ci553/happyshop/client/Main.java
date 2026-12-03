package ci553.happyshop.client;

import ci553.happyshop.account.AccountUser;
import ci553.happyshop.account.LoginModel;
import ci553.happyshop.account.UserRepository;
import ci553.happyshop.account.UserRole;
import ci553.happyshop.client.customer.CustomerController;
import ci553.happyshop.client.customer.CustomerModel;
import ci553.happyshop.client.customer.CustomerView;
import ci553.happyshop.client.login.LoginView;
import ci553.happyshop.client.manager.ManagerView;
import ci553.happyshop.client.orderDashboard.OrderDashboard;
import ci553.happyshop.client.picker.PickerController;
import ci553.happyshop.client.picker.PickerModel;
import ci553.happyshop.client.picker.PickerView;
import ci553.happyshop.client.warehouse.AlertSimulator;
import ci553.happyshop.client.warehouse.HistoryWindow;
import ci553.happyshop.client.warehouse.WarehouseController;
import ci553.happyshop.client.warehouse.WarehouseModel;
import ci553.happyshop.client.warehouse.WarehouseView;
import ci553.happyshop.orderManagement.OrderHub;
import ci553.happyshop.payment.DemoPaymentService;
import ci553.happyshop.payment.PaymentRepository;
import ci553.happyshop.payment.PaymentService;
import ci553.happyshop.reservation.ReservationService;
import ci553.happyshop.storageAccess.DatabaseRW;
import ci553.happyshop.storageAccess.DatabaseRWCreator;
import ci553.happyshop.storageAccess.DatabaseSchema;
import ci553.happyshop.utility.StorageLocation;
import ci553.happyshop.utility.Soundscape;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.sql.SQLException;

/** Application entry point with role-based sign-in and client routing. */
public class Main extends Application {
    private final UserRepository users = new UserRepository();
    private final DatabaseRW database = DatabaseRWCreator.createDatabaseRW();
    private final PaymentService paymentService = new DemoPaymentService();
    private final PaymentRepository paymentRecords = new PaymentRepository();
    private final ReservationService reservationService = new ReservationService();
    private Stage primaryStage;
    private List<Stage> managerWorkspaceStages;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        try {
            DatabaseSchema.initialize();
            ensureOrderStorage();
            reservationService.releaseExpired();
            reservationService.startExpiryWorker();
            OrderHub.getOrderHub().cancelUncompletedCheckouts();
            OrderHub.getOrderHub().expireOverdueCollections();
            OrderHub.getOrderHub().startCollectionExpiryWorker();
            OrderHub.getOrderHub().initializeOrderMap();
            showLogin();
        } catch (SQLException | IOException | RuntimeException e) {
            Alert alert = new Alert(Alert.AlertType.ERROR,
                    "HappyShop could not initialize its data: " + e.getMessage());
            alert.setHeaderText("Startup failed");
            alert.showAndWait();
            Platform.exit();
        }
    }

    private void ensureOrderStorage() throws IOException {
        Files.createDirectories(StorageLocation.orderedPath);
        Files.createDirectories(StorageLocation.progressingPath);
        Files.createDirectories(StorageLocation.readyPath);
        Files.createDirectories(StorageLocation.collectedPath);
        Files.createDirectories(StorageLocation.expiredPath);
        if (Files.notExists(StorageLocation.orderCounterPath)) {
            Files.writeString(StorageLocation.orderCounterPath, "0", StandardOpenOption.CREATE_NEW);
        }
    }

    private void showLogin() {
        LoginModel loginModel = new LoginModel(users);
        new LoginView(loginModel, this::openClient).start(primaryStage);
    }

    private void openClient(AccountUser user) {
        switch (user.role()) {
            case CUSTOMER -> startCustomer(primaryStage, user);
            case PICKER -> startPicker(primaryStage);
            case WAREHOUSE -> startWarehouse(primaryStage);
            case MANAGER -> startManager(primaryStage, user);
        }
    }

    private void startCustomer(Stage stage, AccountUser user) {
        startCustomer(stage, user, this::showLogin);
    }

    private void startCustomer(Stage stage, AccountUser user, Runnable logoutAction) {
        CustomerView view = new CustomerView();
        view.setCustomerDisplayName(user.username().startsWith("guest-") ? "Guest" : user.username());
        CustomerController controller = new CustomerController();
        CustomerModel model = new CustomerModel(database, user, reservationService,
                paymentService, paymentRecords);
        controller.cusModel = model;
        view.cusController = controller;
        view.setLogoutAction(logoutAction);
        model.addPropertyChangeListener(event -> {
            if ("viewState".equals(event.getPropertyName())) {
                view.update((CustomerModel.ViewState) event.getNewValue());
            }
        });
        view.start(stage);
        model.refreshView();
        OrderDashboard dashboard = new OrderDashboard();
        dashboard.registerWithOrderHub();
        trackManagerWorkspaceStage(dashboard.getWindow());
    }

    private void startPicker(Stage stage) {
        startPicker(stage, this::showLogin);
    }

    private void startPicker(Stage stage, Runnable logoutAction) {
        PickerModel model = new PickerModel();
        PickerView view = new PickerView();
        PickerController controller = new PickerController();
        controller.pickerModel = model;
        view.pickerController = controller;
        view.setLogoutAction(logoutAction);
        model.addPropertyChangeListener(event -> {
            if ("viewState".equals(event.getPropertyName())) {
                PickerModel.ViewState state = (PickerModel.ViewState) event.getNewValue();
                view.update(state.orderMapText(), state.orderDetailText());
            }
        });
        view.start(stage);
        model.registerWithOrderHub();
    }

    private void startWarehouse(Stage stage) {
        startWarehouse(stage, this::showLogin);
    }

    private void startWarehouse(Stage stage, Runnable logoutAction) {
        WarehouseView view = new WarehouseView();
        WarehouseController controller = new WarehouseController();
        WarehouseModel model = new WarehouseModel(database);
        controller.model = model;
        view.controller = controller;
        view.setLogoutAction(logoutAction);
        model.view = view;
        view.start(stage);

        HistoryWindow history = new HistoryWindow();
        AlertSimulator alerts = new AlertSimulator();
        model.successHistoryWindow = history;
        model.alertSimulator = alerts;
        history.warehouseView = view;
        alerts.warehouseView = view;
    }

    private void startManager(Stage stage, AccountUser manager) {
        managerWorkspaceStages = new ArrayList<>();
        ManagerView view = new ManagerView(manager, users, database, paymentRecords,
                reservationService,
                () -> {
                    Stage clientStage = new Stage();
                    trackManagerWorkspaceStage(clientStage);
                    startWarehouse(clientStage, clientStage::close);
                },
                () -> {
                    Stage clientStage = new Stage();
                    trackManagerWorkspaceStage(clientStage);
                    startPicker(clientStage, clientStage::close);
                },
                () -> {
                    closeManagerWorkspace();
                    showLogin();
                });
        stage.setOnCloseRequest(event -> closeManagerWorkspace());
        view.start(stage);

        // A manager session opens the four main demo clients together so they can
        // be used side by side during a shop-floor walkthrough.
        AccountUser guest = new AccountUser("guest-manager-session", UserRole.CUSTOMER);
        Stage customerStage = new Stage();
        trackManagerWorkspaceStage(customerStage);
        startCustomer(customerStage, guest, customerStage::close);

        Stage warehouseStage = new Stage();
        trackManagerWorkspaceStage(warehouseStage);
        startWarehouse(warehouseStage, warehouseStage::close);
    }

    private void trackManagerWorkspaceStage(Stage stage) {
        if (managerWorkspaceStages != null && stage != primaryStage) {
            managerWorkspaceStages.add(stage);
        }
    }

    private void closeManagerWorkspace() {
        if (managerWorkspaceStages == null) return;
        for (Stage stage : List.copyOf(managerWorkspaceStages)) stage.close();
        managerWorkspaceStages = null;
    }

    @Override
    public void stop() {
        Soundscape.close();
        reservationService.close();
        OrderHub.getOrderHub().close();
    }
}
