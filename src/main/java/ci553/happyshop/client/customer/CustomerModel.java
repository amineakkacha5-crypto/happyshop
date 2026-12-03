package ci553.happyshop.client.customer;

import ci553.happyshop.account.AccountUser;
import ci553.happyshop.catalogue.Order;
import ci553.happyshop.catalogue.PickupStore;
import ci553.happyshop.catalogue.Product;
import ci553.happyshop.catalogue.Trolley;
import ci553.happyshop.orderManagement.OrderHub;
import ci553.happyshop.collection.CollectionOrderRepository;
import ci553.happyshop.payment.DemoPaymentService;
import ci553.happyshop.payment.PaymentRepository;
import ci553.happyshop.payment.PaymentResult;
import ci553.happyshop.payment.PaymentService;
import ci553.happyshop.reservation.ReservationResult;
import ci553.happyshop.reservation.ReservationService;
import ci553.happyshop.storageAccess.DatabaseRW;
import ci553.happyshop.storageAccess.PickupStoreRepository;
import ci553.happyshop.utility.StorageLocation;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Customer use cases; the view observes immutable state snapshots. */
public class CustomerModel {
    public record ViewState(String imageUrl, String productMessage, String receipt,
                            List<Product> searchResults, List<Product> trolley,
                            String reservationMessage, List<PickupStore> pickupStores,
                            PickupStore selectedStore, boolean canAddSelectedProduct,
                            boolean canCheckout) {
        public ViewState {
            searchResults = List.copyOf(searchResults);
            trolley = List.copyOf(trolley);
            pickupStores = pickupStores == null ? List.of() : List.copyOf(pickupStores);
        }
    }

    /** Kept for the coursework's existing tests; production wiring uses property changes. */
    @Deprecated
    public CustomerView cusView;

    private final DatabaseRW database;
    private final String username;
    private final ReservationService reservations;
    private final PaymentService payments;
    private final PaymentRepository paymentRecords;
    private final PickupStoreRepository pickupStoreRepository;
    private final CollectionOrderRepository collectionOrders = new CollectionOrderRepository();
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private final Trolley trolley = new Trolley();
    private final ArrayList<Product> searchResults = new ArrayList<>();

    private Product selectedProduct;
    private String productMessage = "Search for a product to begin.";
    private String receipt = "";
    private String reservationMessage = "";
    private String activeReservationId;
    private LocalDateTime reservationExpiresAt;
    private List<PickupStore> pickupStores = List.of();
    private PickupStore selectedStore;
    private String collectionReference = "";
    private LocalDateTime collectBy;

    public CustomerModel(DatabaseRW database) {
        this(database, "guest", null, new DemoPaymentService(), null, null);
    }

    public CustomerModel(DatabaseRW database, AccountUser user, ReservationService reservations,
                         PaymentService payments, PaymentRepository paymentRecords) {
        this(database, user.username(), reservations, payments, paymentRecords, new PickupStoreRepository());
    }

    public CustomerModel(DatabaseRW database, AccountUser user, ReservationService reservations,
                         PaymentService payments, PaymentRepository paymentRecords,
                         PickupStoreRepository pickupStoreRepository) {
        this(database, user.username(), reservations, payments, paymentRecords, pickupStoreRepository);
    }

    private CustomerModel(DatabaseRW database, String username, ReservationService reservations,
                          PaymentService payments, PaymentRepository paymentRecords,
                          PickupStoreRepository pickupStoreRepository) {
        this.database = database;
        this.username = username;
        this.reservations = reservations;
        this.payments = payments;
        this.paymentRecords = paymentRecords;
        this.pickupStoreRepository = pickupStoreRepository;
        if (pickupStoreRepository != null) {
            try {
                pickupStores = pickupStoreRepository.listStores();
                if (!pickupStores.isEmpty()) selectedStore = pickupStores.get(0);
            } catch (RuntimeException e) {
                System.err.println("Pickup stores are not available: " + e.getMessage());
            }
        }
    }

    public void addPropertyChangeListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(listener);
    }

    public void refreshView() {
        publish();
    }

    void search(String id, String keyword) {
        String query = id == null ? "" : id.trim();
        if (query.isEmpty()) query = keyword == null ? "" : keyword.trim();
        searchResults.clear();
        selectedProduct = null;
        if (query.isEmpty()) {
            productMessage = "Enter a product ID or keyword.";
        } else {
            searchResults.addAll(database.searchProducts(query));
            applyStoreStock(searchResults);
            productMessage = searchResults.isEmpty()
                    ? "No products matched your search."
                    : searchResults.size() + " product(s) found. Select one to see details.";
        }
        receipt = "";
        publish();
    }

    void selectSearchResult(Product product) {
        selectedProduct = product;
        productMessage = product == null ? "Select a product."
                : String.format("%s — %s\n£%.2f each; %d currently available.",
                product.getProductId(), product.getProductDescription(),
                product.getUnitPrice(), product.getStockQuantity());
        publish();
    }

    void selectStore(PickupStore store) {
        if (store == null || store.equals(selectedStore)) return;
        invalidateReservation();
        selectedStore = store;
        applyStoreStock(searchResults);
        applyStoreStock(trolley.getProducts());
        if (selectedProduct != null) {
            selectedProduct = searchResults.stream()
                    .filter(product -> product.getProductId().equals(selectedProduct.getProductId()))
                    .findFirst().orElse(null);
        }
        productMessage = "Pickup at " + store + ". Stock shown is for this store.";
        publish();
    }

    void addToTrolley() {
        if (selectedProduct == null) {
            productMessage = "Search for and select an available product first.";
        } else if (selectedProduct.getStockQuantity() <= 0) {
            productMessage = "That product is currently out of stock.";
        } else {
            invalidateReservation();
            Product trolleyItem = new Product(selectedProduct.getProductId(),
                    selectedProduct.getProductDescription(), selectedProduct.getProductImageName(),
                    selectedProduct.getUnitPrice(), 1, selectedProduct.getStockQuantity());
            Product alreadyAdded = trolley.getProducts().stream()
                    .filter(product -> product.getProductId().equals(trolleyItem.getProductId()))
                    .findFirst().orElse(null);
            if (alreadyAdded != null && alreadyAdded.getOrderedQuantity() >= alreadyAdded.getStockQuantity()) {
                productMessage = "You already have all available units of this item in your trolley.";
                publish();
                return;
            }
            trolley.addProduct(trolleyItem);
            productMessage = "Added to trolley.";
        }
        receipt = "";
        publish();
    }

    void changeQuantity(String productId, int delta) {
        Product item = trolley.getProducts().stream()
                .filter(product -> product.getProductId().equals(productId)).findFirst().orElse(null);
        if (item == null) return;
        if (delta > 0 && item.getOrderedQuantity() + delta > item.getStockQuantity()) {
            productMessage = "Only " + item.getStockQuantity() + " available at " + storeLabel() + ".";
            publish();
            return;
        }
        invalidateReservation();
        trolley.changeQuantity(productId, delta);
        publish();
    }

    void removeProduct(String productId) {
        invalidateReservation();
        trolley.removeProduct(productId);
        publish();
    }

    void reserveTrolley() {
        if (reservations == null) {
            reservationMessage = "Reservations are available after signing in.";
        } else if (trolley.getProducts().isEmpty()) {
            reservationMessage = "Your trolley is empty.";
        } else {
            invalidateReservation();
            ReservationResult result = reservations.reserve(username,
                    selectedStore == null ? null : selectedStore.id(),
                    trolley.getProducts(), Duration.ofMinutes(10));
            if (result.successful()) {
                activeReservationId = result.reservationId();
                reservationExpiresAt = result.expiresAt();
                reservationMessage = "Stock held until " + reservationExpiresAt.toLocalTime().withNano(0) + ".";
            } else {
                reservationMessage = formatReservationFailure(result);
            }
        }
        publish();
    }

    void cancel() {
        invalidateReservation();
        trolley.clear();
        receipt = "";
        productMessage = "Trolley cleared.";
        publish();
    }

    void closeReceipt() {
        receipt = "";
        publish();
    }

    public void checkOut() {
        checkOut("DEMO_APPROVED");
    }

    void checkOut(String paymentMode) {
        if (trolley.getProducts().isEmpty()) {
            productMessage = "Your trolley is empty.";
            receipt = "";
            publish();
            return;
        }

        if (selectedStore == null) {
            productMessage = "Choose a pickup store before checkout.";
            publish();
            return;
        }
        ArrayList<Product> items = new ArrayList<>(trolley.getProducts());
        if (reservations == null) {
            checkOutWithoutReservation(items, paymentMode);
            publish();
            return;
        }

        if (activeReservationId == null || !reservations.isActive(activeReservationId, username)) {
            activeReservationId = null;
            reserveTrolley();
            if (activeReservationId == null) return;
        }

        BigDecimal total = total(items);
        PaymentResult payment = payments.authorize(username, total, paymentMode);
        if (!payment.approved()) {
            productMessage = payment.message();
            publish();
            return;
        }

        collectionReference = collectionOrders.newReference();
        collectBy = LocalDateTime.now().plusDays(7);
        Order order = OrderHub.getOrderHub().newOrder(items, selectedStore, username,
                activeReservationId, collectionReference, collectBy);
        if (order == null) {
            reservations.cancel(activeReservationId, username);
            activeReservationId = null;
            productMessage = "Could not save the order. The reservation was released; please try again.";
            publish();
            return;
        }

        if (!reservations.complete(activeReservationId, username)) {
            OrderHub.getOrderHub().cancelOrder(order.getOrderId());
            reservations.cancel(activeReservationId, username);
            activeReservationId = null;
            productMessage = "The reservation expired before checkout completed. Please try again.";
            publish();
            return;
        }

        try {
            paymentRecords.record(payment, username, order.getOrderId());
        } catch (RuntimeException e) {
            // The demo authorization has no external charge. Keep the valid order,
            // but make the missing audit record visible to the customer.
            reservationMessage = "Order placed, but its demo payment record could not be saved.";
        }
        activeReservationId = null;
        showOrder(order, payment.message());
    }

    private void checkOutWithoutReservation(ArrayList<Product> items, String paymentMode) {
        PaymentResult payment = payments.authorize(username, total(items), paymentMode);
        if (!payment.approved()) {
            productMessage = payment.message();
            return;
        }
        ArrayList<Product> unavailable = database.purchaseStocks(items);
        if (!unavailable.isEmpty()) {
            productMessage = formatUnavailable(unavailable);
            return;
        }
        Order order = OrderHub.getOrderHub().newOrder(items);
        if (order == null) {
            productMessage = "Could not save the order after stock was updated. Contact the manager.";
            return;
        }
        showOrder(order, payment.message());
    }

    private void showOrder(Order order, String paymentMessage) {
        StringBuilder details = new StringBuilder("Order ").append(order.getOrderId())
                .append("\n").append(paymentMessage).append("\n\n");
        if (order.getCollectionReference() != null) {
            details.append("Pickup at ").append(order.getPickupStore()).append('\n')
                    .append("Collection reference: ").append(order.getCollectionReference()).append('\n')
                    .append("Collect by: ").append(order.getCollectBy().toLocalDate()).append("\n\n");
        }
        for (Product item : order.getProductList()) {
            details.append(String.format("%s  %s  x%d  £%.2f%n", item.getProductId(),
                    item.getProductDescription(), item.getOrderedQuantity(),
                    item.getUnitPrice() * item.getOrderedQuantity()));
        }
        details.append(String.format("\nTotal: £%.2f", total(order.getProductList())));
        receipt = details.toString();
        collectionReference = order.getCollectionReference() == null ? "" : order.getCollectionReference();
        collectBy = order.getCollectBy();
        productMessage = "Thank you for shopping with us.";
        reservationMessage = "";
        trolley.clear();
        selectedProduct = null;
        publish();
    }

    private void invalidateReservation() {
        if (activeReservationId != null && reservations != null) {
            reservations.cancel(activeReservationId, username);
            activeReservationId = null;
            reservationExpiresAt = null;
            reservationMessage = "Reservation released because the trolley changed.";
        }
    }

    private static BigDecimal total(List<Product> items) {
        BigDecimal total = BigDecimal.ZERO;
        for (Product item : items) {
            total = total.add(BigDecimal.valueOf(item.getUnitPrice())
                    .multiply(BigDecimal.valueOf(item.getOrderedQuantity())));
        }
        return total.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private String formatReservationFailure(ReservationResult result) {
        return result.unavailable().isEmpty() ? result.message() : formatUnavailable(result.unavailable());
    }

    private static String formatUnavailable(List<Product> products) {
        StringBuilder message = new StringBuilder("Stock changed. Update these items and try again:\n");
        for (Product product : products) {
            message.append("• ").append(product.getProductId()).append(" — ")
                    .append(product.getStockQuantity()).append(" available, ")
                    .append(product.getOrderedQuantity()).append(" requested\n");
        }
        return message.toString();
    }

    private void publish() {
        String imageUrl = "imageHolder.jpg";
        if (selectedProduct != null && selectedProduct.getProductImageName() != null) {
            Path image = StorageLocation.imageFolderPath.resolve(selectedProduct.getProductImageName());
            imageUrl = image.toUri().toString();
        }
        ViewState state = new ViewState(imageUrl, productMessage, receipt,
                searchResults, trolley.getProducts(), reservationMessage, pickupStores, selectedStore,
                selectedProduct != null && selectedProduct.getStockQuantity() > 0 && canAddSelectedProduct(),
                !trolley.getProducts().isEmpty() && selectedStore != null);
        changes.firePropertyChange("viewState", null, state);
        if (cusView != null) {
            cusView.update(state);
        }
    }

    private void applyStoreStock(List<Product> products) {
        if (pickupStoreRepository != null && selectedStore != null) {
            pickupStoreRepository.applyStoreAvailability(selectedStore.id(), products);
        }
    }

    private String storeLabel() {
        return selectedStore == null ? "the selected store" : selectedStore.name();
    }

    private boolean canAddSelectedProduct() {
        if (selectedProduct == null) return false;
        Product inTrolley = trolley.getProducts().stream()
                .filter(item -> item.getProductId().equals(selectedProduct.getProductId()))
                .findFirst().orElse(null);
        return inTrolley == null || inTrolley.getOrderedQuantity() < inTrolley.getStockQuantity();
    }

    // Retained as a convenience for existing coursework exercises.
    public Trolley getTrolley() {
        return trolley;
    }
}
