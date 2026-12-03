package ci553.happyshop.orderManagement;

import ci553.happyshop.catalogue.Order;
import ci553.happyshop.catalogue.PickupStore;
import ci553.happyshop.catalogue.Product;
import ci553.happyshop.collection.CollectionOrderInfo;
import ci553.happyshop.collection.CollectionOrderRepository;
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
    private final Path readyPath = StorageLocation.readyPath;
    private final Path collectedPath = StorageLocation.collectedPath;
    private final Path expiredPath = StorageLocation.expiredPath;
    private final CollectionOrderRepository collections = new CollectionOrderRepository();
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
        return newOrder(products, null, null, null, null, null);
    }

    public synchronized Order newOrder(ArrayList<Product> products, PickupStore store, String username,
                                       String reservationId, String collectionReference,
                                       LocalDateTime collectBy) {
        if (products == null || products.isEmpty()) return null;
        int orderId = OrderCounter.generateOrderId();
        if (orderId < 1) {
            System.err.println("Could not allocate an order ID.");
            return null;
        }
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        LocalDateTime createdAt = LocalDateTime.now();
        Order order = new Order(orderId, OrderState.ORDERED, timestamp, products,
                store, collectionReference, collectBy);
        if (!OrderFileManager.createOrderFile(orderedPath, orderId, order.orderDetails())) {
            return null;
        }
        if (store != null) {
            try {
                collections.create(orderId, store, username, collectionReference, reservationId,
                        createdAt, collectBy);
            } catch (RuntimeException e) {
                OrderFileManager.deleteOrderFile(orderedPath, orderId);
                System.err.println("Could not register the pickup order: " + e.getMessage());
                return null;
            }
        }
        orderMap.put(orderId, OrderState.ORDERED);
        publishOrderMap();
        return order;
    }

    public boolean cancelOrder(int orderId) {
        synchronized (this) {
            if (orderMap.get(orderId) != OrderState.ORDERED) return false;
            CollectionOrderInfo collection = collections.findByOrderId(orderId);
            if (collection != null && !collections.cancel(orderId)) return false;
            if (!OrderFileManager.deleteOrderFile(orderedPath, orderId)) {
                if (collection != null) collections.setStatus(orderId, "CANCELLED", "ORDERED");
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

        CollectionOrderInfo collection = collections.findByOrderId(orderId);
        if (current == OrderState.ORDERED && newState == OrderState.PROGRESSING) {
            if (collection != null && !collections.setStatus(orderId, "ORDERED", "PROGRESSING")) return false;
            if (!OrderFileManager.updateAndMoveOrderFile(orderId, newState, orderedPath, progressingPath)) {
                if (collection != null) collections.setStatus(orderId, "PROGRESSING", "ORDERED");
                return false;
            }
            orderMap.put(orderId, newState);
            publishOrderMap();
            String details = OrderFileManager.readOrderFile(progressingPath, orderId);
            requestingPicker.setOrderDetail(details == null ? "Order file could not be read." : details);
            return true;
        }

        if (current == OrderState.PROGRESSING && newState == OrderState.READY_FOR_COLLECTION) {
            if (collection == null || !collections.setStatus(orderId, "PROGRESSING", "READY_FOR_COLLECTION")) return false;
            if (!OrderFileManager.updateAndMoveOrderFile(orderId, newState, progressingPath, readyPath)) {
                if (collection != null) collections.setStatus(orderId, "READY_FOR_COLLECTION", "PROGRESSING");
                return false;
            }
            orderMap.put(orderId, newState);
            publishOrderMap();
            requestingPicker.setOrderDetail("");
            return true;
        }

        if (current == OrderState.PROGRESSING && newState == OrderState.COLLECTED) {
            if (collection != null) return false;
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

    /** Validates the printed pickup reference before handing an order to a customer. */
    public synchronized boolean markCollectedByReference(String reference) {
        CollectionOrderInfo info = collections.findByReference(reference);
        if (info == null || !"READY_FOR_COLLECTION".equals(info.status()) ||
                info.collectBy().isBefore(LocalDateTime.now()) ||
                orderMap.get(info.orderId()) != OrderState.READY_FOR_COLLECTION) return false;
        if (!collections.setStatus(info.orderId(), "READY_FOR_COLLECTION", "COLLECTED")) return false;
        if (!OrderFileManager.updateAndMoveOrderFile(info.orderId(), OrderState.COLLECTED,
                readyPath, collectedPath)) {
            collections.setStatus(info.orderId(), "COLLECTED", "READY_FOR_COLLECTION");
            return false;
        }
        orderMap.put(info.orderId(), OrderState.COLLECTED);
        publishOrderMap();
        removeCollectedOrder(info.orderId());
        return true;
    }

    public void startCollectionExpiryWorker() {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                expireOverdueCollections();
            } catch (RuntimeException e) {
                System.err.println("Could not expire overdue collections: " + e.getMessage());
            }
        }, 1, 1, TimeUnit.HOURS);
    }

    public synchronized int expireOverdueCollections() {
        List<Integer> expired = collections.expireOverdue();
        for (int orderId : expired) {
            OrderFileManager.updateAndMoveOrderFile(orderId, OrderState.EXPIRED, readyPath, expiredPath);
            orderMap.remove(orderId);
        }
        if (!expired.isEmpty()) {
            if (Platform.isFxApplicationThread()) publishOrderMap();
            else {
                try {
                    Platform.runLater(this::publishOrderMap);
                } catch (IllegalStateException ignored) { }
            }
        }
        return expired.size();
    }

    /** Cleans up an order file if the customer reservation expired before payment commit. */
    public synchronized int cancelUncompletedCheckouts() {
        List<Integer> cancelled = collections.cancelUncompletedCheckouts();
        Path[] orderPaths = {orderedPath, progressingPath, readyPath};
        for (int orderId : cancelled) {
            for (Path directory : orderPaths) OrderFileManager.deleteOrderFile(directory, orderId);
            orderMap.remove(orderId);
        }
        if (!cancelled.isEmpty()) publishOrderMap();
        return cancelled.size();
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
            CollectionOrderInfo collection = collections.findByOrderId(orderId);
            if (collection == null || "ORDERED".equals(collection.status())) {
                orderMap.put(orderId, OrderState.ORDERED);
            } else if ("PROGRESSING".equals(collection.status()) &&
                    collections.setStatus(orderId, "PROGRESSING", "ORDERED")) {
                orderMap.put(orderId, OrderState.ORDERED);
            } else {
                reconcileFileToCollectionState(orderId, orderedPath, collection.status());
            }
        }
        // A process restart loses in-memory picker ownership. Requeue those orders
        // so they can be claimed again instead of remaining stuck or double-claimed.
        for (int orderId : orderIdsLoader(progressingPath)) {
            CollectionOrderInfo collection = collections.findByOrderId(orderId);
            if (collection != null && !"ORDERED".equals(collection.status()) &&
                    !"PROGRESSING".equals(collection.status())) {
                reconcileFileToCollectionState(orderId, progressingPath, collection.status());
                continue;
            }
            boolean canRequeue = collection == null || "PROGRESSING".equals(collection.status()) ||
                    ("ORDERED".equals(collection.status()) &&
                            collections.setStatus(orderId, "ORDERED", "PROGRESSING"));
            boolean resetToOrdered = canRequeue && (collection == null ||
                    collections.setStatus(orderId, "PROGRESSING", "ORDERED"));
            if (resetToOrdered && OrderFileManager.updateAndMoveOrderFile(orderId, OrderState.ORDERED,
                    progressingPath, orderedPath)) {
                orderMap.put(orderId, OrderState.ORDERED);
            } else {
                if (collection != null && resetToOrdered) {
                    collections.setStatus(orderId, "ORDERED", "PROGRESSING");
                }
                orderMap.put(orderId, OrderState.PROGRESSING);
            }
        }
        for (int orderId : orderIdsLoader(readyPath)) {
            CollectionOrderInfo collection = collections.findByOrderId(orderId);
            if (collection == null || "READY_FOR_COLLECTION".equals(collection.status())) {
                orderMap.put(orderId, OrderState.READY_FOR_COLLECTION);
            } else if ("PROGRESSING".equals(collection.status()) &&
                    collections.setStatus(orderId, "PROGRESSING", "READY_FOR_COLLECTION")) {
                orderMap.put(orderId, OrderState.READY_FOR_COLLECTION);
            } else if ("ORDERED".equals(collection.status()) &&
                    collections.setStatus(orderId, "ORDERED", "PROGRESSING") &&
                    collections.setStatus(orderId, "PROGRESSING", "READY_FOR_COLLECTION")) {
                orderMap.put(orderId, OrderState.READY_FOR_COLLECTION);
            } else {
                CollectionOrderInfo current = collections.findByOrderId(orderId);
                if (current != null) reconcileFileToCollectionState(orderId, readyPath, current.status());
            }
        }
        publishOrderMap();
    }

    private void reconcileFileToCollectionState(int orderId, Path source, String status) {
        if ("READY_FOR_COLLECTION".equals(status)) {
            if (OrderFileManager.updateAndMoveOrderFile(orderId, OrderState.READY_FOR_COLLECTION, source, readyPath)) {
                orderMap.put(orderId, OrderState.READY_FOR_COLLECTION);
            }
        } else if ("COLLECTED".equals(status)) {
            OrderFileManager.updateAndMoveOrderFile(orderId, OrderState.COLLECTED, source, collectedPath);
        } else if ("EXPIRED".equals(status)) {
            OrderFileManager.updateAndMoveOrderFile(orderId, OrderState.EXPIRED, source, expiredPath);
        } else if ("CANCELLED".equals(status)) {
            OrderFileManager.deleteOrderFile(source, orderId);
        }
    }

    private synchronized void publishOrderMap() {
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
