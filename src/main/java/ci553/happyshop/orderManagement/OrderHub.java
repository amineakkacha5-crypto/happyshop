package ci553.happyshop.orderManagement;

import ci553.happyshop.catalogue.Order;
import ci553.happyshop.catalogue.Product;
import ci553.happyshop.client.orderDashboard.OrderDashboard;
import ci553.happyshop.client.picker.PickerModel;
import ci553.happyshop.storageAccess.OrderFileManager;
import ci553.happyshop.utility.StorageLocation;
import javafx.application.Platform;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Owns order transitions and publishes immutable snapshots to JavaFX clients. */
public final class OrderHub implements AutoCloseable {
    private static final String ORDER_MAP_PROPERTY = "orderMap";
    private static final OrderHub INSTANCE = new OrderHub();

    private final Path orderedPath = StorageLocation.orderedPath;
    private final Path progressingPath = StorageLocation.progressingPath;
    private final Path collectedPath = StorageLocation.collectedPath;
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "happyshop-collected-order-cleanup");
        thread.setDaemon(true);
        return thread;
    });
    private final TreeMap<Integer, OrderState> orderMap = new TreeMap<>();

    private OrderHub() {}

    public static OrderHub getOrderHub() {
        return INSTANCE;
    }

    public void addPropertyChangeListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(ORDER_MAP_PROPERTY, listener);
    }

    public void removePropertyChangeListener(PropertyChangeListener listener) {
        changes.removePropertyChangeListener(ORDER_MAP_PROPERTY, listener);
    }

    public synchronized Order newOrder(ArrayList<Product> products) {
        if (products == null || products.isEmpty()) return null;
        int orderId = OrderCounter.generateOrderId();
        if (orderId < 1) {
            System.err.println("Could not allocate an order ID.");
            return null;
        }
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        Order order = new Order(orderId, OrderState.ORDERED, timestamp, products);
        if (!OrderFileManager.createOrderFile(orderedPath, orderId, order.orderDetails())) {
            return null;
        }
        orderMap.put(orderId, OrderState.ORDERED);
        publishOrderMap();
        return order;
    }

    public boolean cancelOrder(int orderId) {
        synchronized (this) {
            if (orderMap.get(orderId) != OrderState.ORDERED ||
                    !OrderFileManager.deleteOrderFile(orderedPath, orderId)) {
                return false;
            }
            orderMap.remove(orderId);
            publishOrderMap();
            return true;
        }
    }

    public void registerOrderDashboard(OrderDashboard dashboard) {
        addPropertyChangeListener(event -> dashboard.setOrderMap(copyMap(event)));
        dashboard.setOrderMap(getOrderMap());
    }

    public void registerPickerModel(PickerModel pickerModel) {
        addPropertyChangeListener(event -> pickerModel.setOrderMap(copyMap(event)));
        pickerModel.setOrderMap(getOrderMap());
    }

    private static TreeMap<Integer, OrderState> copyMap(java.beans.PropertyChangeEvent event) {
        return new TreeMap<>((TreeMap<Integer, OrderState>) event.getNewValue());
    }

    /** State is persisted first; observers see a transition only after it succeeds. */
    public synchronized boolean requestOrderStateChange(int orderId, OrderState newState,
                                                        PickerModel requestingPicker) {
        OrderState current = orderMap.get(orderId);
        if (current == null || requestingPicker == null || !requestingPicker.ownsOrder(orderId)) {
            return false;
        }

        if (current == OrderState.ORDERED && newState == OrderState.PROGRESSING) {
            if (!OrderFileManager.updateAndMoveOrderFile(orderId, newState, orderedPath, progressingPath)) {
                return false;
            }
            orderMap.put(orderId, newState);
            publishOrderMap();
            String details = OrderFileManager.readOrderFile(progressingPath, orderId);
            requestingPicker.setOrderDetail(details == null ? "Order file could not be read." : details);
            return true;
        }

        if (current == OrderState.PROGRESSING && newState == OrderState.COLLECTED) {
            if (!OrderFileManager.updateAndMoveOrderFile(orderId, newState, progressingPath, collectedPath)) {
                return false;
            }
            orderMap.put(orderId, newState);
            publishOrderMap();
            requestingPicker.setOrderDetail("");
            removeCollectedOrder(orderId);
            return true;
        }
        return false;
    }

    private synchronized void removeCollectedOrder(int orderId) {
        scheduler.schedule(() -> {
            try {
                Platform.runLater(() -> {
                    synchronized (OrderHub.this) {
                        if (orderMap.get(orderId) == OrderState.COLLECTED) {
                            orderMap.remove(orderId);
                            publishOrderMap();
                        }
                    }
                });
            } catch (IllegalStateException e) {
                System.err.println("JavaFX closed before collected-order cleanup.");
            }
        }, 10, TimeUnit.SECONDS);
    }

    public synchronized void initializeOrderMap() {
        orderMap.clear();
        for (int orderId : orderIdsLoader(orderedPath)) {
            orderMap.put(orderId, OrderState.ORDERED);
        }
        // A process restart loses in-memory picker ownership. Requeue those orders
        // so they can be claimed again instead of remaining stuck or double-claimed.
        for (int orderId : orderIdsLoader(progressingPath)) {
            if (OrderFileManager.updateAndMoveOrderFile(orderId, OrderState.ORDERED,
                    progressingPath, orderedPath)) {
                orderMap.put(orderId, OrderState.ORDERED);
            } else {
                orderMap.put(orderId, OrderState.PROGRESSING);
            }
        }
        publishOrderMap();
    }

    private void publishOrderMap() {
        changes.firePropertyChange(ORDER_MAP_PROPERTY, null, new TreeMap<>(orderMap));
    }

    private List<Integer> orderIdsLoader(Path directory) {
        ArrayList<Integer> ids = new ArrayList<>();
        if (!Files.isDirectory(directory)) return ids;
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".txt")) {
                    try {
                        ids.add(Integer.parseInt(name.substring(0, name.length() - 4)));
                    } catch (NumberFormatException e) {
                        System.err.println("Ignoring invalid order file: " + name);
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Could not read " + directory + ": " + e.getMessage());
        }
        return ids;
    }

    public synchronized TreeMap<Integer, OrderState> getOrderMap() {
        return new TreeMap<>(orderMap);
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
