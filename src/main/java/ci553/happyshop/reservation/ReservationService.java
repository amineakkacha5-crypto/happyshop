package ci553.happyshop.reservation;

import ci553.happyshop.catalogue.Product;
import ci553.happyshop.storageAccess.DatabaseRWCreator;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Reserves available stock in Derby and releases unclaimed holds after expiry. */
public class ReservationService implements AutoCloseable {
    private record StockHold(String productId, int quantity, String storeId) {}
    private final String dbUrl = DatabaseRWCreator.dbURL;
    private final ScheduledExecutorService expiryWorker = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "happyshop-reservation-expiry");
        thread.setDaemon(true);
        return thread;
    });

    public void startExpiryWorker() {
        expiryWorker.scheduleAtFixedRate(() -> {
            try {
                releaseExpired();
            } catch (RuntimeException e) {
                System.err.println("Could not release expired reservations: " + e.getMessage());
            }
        }, 1, 1, TimeUnit.MINUTES);
    }

    public ReservationResult reserve(String username, List<Product> products, Duration lifetime) {
        return reserve(username, null, products, lifetime);
    }

    /** Reserves from the chosen branch and keeps ProductTable as the total-stock aggregate. */
    public ReservationResult reserve(String username, String storeId, List<Product> products, Duration lifetime) {
        if (username == null || username.isBlank() || products == null || products.isEmpty()) {
            return new ReservationResult(false, null, null, List.of(), "Your trolley is empty.");
        }
        if (lifetime == null || lifetime.isNegative() || lifetime.isZero()) {
            return new ReservationResult(false, null, null, List.of(), "Reservation time must be positive.");
        }
        try {
            releaseExpired();
            String reservationId = UUID.randomUUID().toString();
            LocalDateTime expiresAt = LocalDateTime.now().plus(lifetime);
            ArrayList<Product> unavailable = new ArrayList<>();
            try (Connection connection = DriverManager.getConnection(dbUrl)) {
                connection.setAutoCommit(false);
                try (PreparedStatement decrement = connection.prepareStatement(
                        "UPDATE ProductTable SET inStock = inStock - ? WHERE productID = ? AND inStock >= ?");
                     PreparedStatement currentStock = connection.prepareStatement(
                             "SELECT inStock FROM ProductTable WHERE productID = ?");
                     PreparedStatement decrementAtStore = connection.prepareStatement(
                             "UPDATE StoreStock SET inStock=inStock-? WHERE storeId=? AND productId=? AND inStock>=?");
                     PreparedStatement currentStoreStock = connection.prepareStatement(
                             "SELECT inStock FROM StoreStock WHERE storeId=? AND productId=?");
                     PreparedStatement insert = connection.prepareStatement(
                             "INSERT INTO ReservationItem(reservationId, username, productId, quantity, expiresAt, " +
                                     "reservationStatus, storeId) VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?)")) {
                    for (Product product : products) {
                        int quantity = product.getOrderedQuantity();
                        if (quantity < 1) {
                            product.setStockQuantity(0);
                            unavailable.add(product);
                            continue;
                        }
                        boolean available;
                        if (storeId == null) {
                            decrement.setInt(1, quantity);
                            decrement.setString(2, product.getProductId());
                            decrement.setInt(3, quantity);
                            available = decrement.executeUpdate() == 1;
                            if (!available) {
                                currentStock.setString(1, product.getProductId());
                                try (ResultSet result = currentStock.executeQuery()) {
                                    product.setStockQuantity(result.next() ? result.getInt(1) : 0);
                                }
                            }
                        } else {
                            decrementAtStore.setInt(1, quantity);
                            decrementAtStore.setString(2, storeId);
                            decrementAtStore.setString(3, product.getProductId());
                            decrementAtStore.setInt(4, quantity);
                            available = decrementAtStore.executeUpdate() == 1;
                            if (available) {
                                decrement.setInt(1, quantity);
                                decrement.setString(2, product.getProductId());
                                decrement.setInt(3, quantity);
                                available = decrement.executeUpdate() == 1;
                            }
                            if (!available) {
                                currentStoreStock.setString(1, storeId);
                                currentStoreStock.setString(2, product.getProductId());
                                try (ResultSet result = currentStoreStock.executeQuery()) {
                                    product.setStockQuantity(result.next() ? result.getInt(1) : 0);
                                }
                            }
                        }
                        if (!available) {
                            unavailable.add(product);
                            continue;
                        }
                        insert.setString(1, reservationId);
                        insert.setString(2, username);
                        insert.setString(3, product.getProductId());
                        insert.setInt(4, quantity);
                        insert.setTimestamp(5, Timestamp.valueOf(expiresAt));
                        insert.setString(6, storeId);
                        insert.executeUpdate();
                    }
                    if (!unavailable.isEmpty()) {
                        connection.rollback();
                        return new ReservationResult(false, null, null, unavailable,
                                "Stock changed; no reservation was made.");
                    }
                    connection.commit();
                    return new ReservationResult(true, reservationId, expiresAt, List.of(), "Stock reserved.");
                } catch (SQLException e) {
                    connection.rollback();
                    throw e;
                }
            }
        } catch (SQLException e) {
            return new ReservationResult(false, null, null, List.of(),
                    "Could not reserve stock: " + e.getMessage());
        }
    }

    /** Mark a valid reservation as consumed; stock stays deducted for the paid order. */
    public boolean complete(String reservationId, String username) {
        if (reservationId == null) return false;
        try {
            releaseExpired();
            try (Connection connection = DriverManager.getConnection(dbUrl);
                 PreparedStatement update = connection.prepareStatement(
                         "UPDATE ReservationItem SET reservationStatus='COMPLETED' " +
                                 "WHERE reservationId=? AND username=? AND reservationStatus='ACTIVE' " +
                                 "AND expiresAt > CURRENT_TIMESTAMP")) {
                update.setString(1, reservationId);
                update.setString(2, username);
                return update.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            System.err.println("Could not complete reservation: " + e.getMessage());
            return false;
        }
    }

    public boolean isActive(String reservationId, String username) {
        if (reservationId == null) return false;
        try {
            releaseExpired();
            try (Connection connection = DriverManager.getConnection(dbUrl);
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT COUNT(*) FROM ReservationItem WHERE reservationId=? AND username=? " +
                                 "AND reservationStatus='ACTIVE' AND expiresAt > CURRENT_TIMESTAMP")) {
                statement.setString(1, reservationId);
                statement.setString(2, username);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() && result.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean cancel(String reservationId, String username) {
        if (reservationId == null) return false;
        try (Connection connection = DriverManager.getConnection(dbUrl)) {
            connection.setAutoCommit(false);
            try {
                ArrayList<StockHold> holds = new ArrayList<>();
                try (PreparedStatement rows = connection.prepareStatement(
                        "SELECT productId, quantity, storeId FROM ReservationItem WHERE reservationId=? " +
                                "AND username=? AND reservationStatus='ACTIVE' FOR UPDATE")) {
                rows.setString(1, reservationId);
                rows.setString(2, username);
                try (ResultSet result = rows.executeQuery()) {
                    while (result.next()) {
                        holds.add(new StockHold(result.getString("productId"), result.getInt("quantity"),
                                result.getString("storeId")));
                    }
                }
                }
                if (holds.isEmpty()) {
                    connection.rollback();
                    return false;
                }
                restoreHolds(connection, holds);
                int marked;
                try (PreparedStatement mark = connection.prepareStatement(
                        "UPDATE ReservationItem SET reservationStatus='CANCELLED' " +
                                "WHERE reservationId=? AND username=? AND reservationStatus='ACTIVE'")) {
                    mark.setString(1, reservationId);
                    mark.setString(2, username);
                    marked = mark.executeUpdate();
                }
                if (marked == 0) {
                    connection.rollback();
                    return false;
                }
                connection.commit();
                return true;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Could not cancel reservation: " + e.getMessage());
            return false;
        }
    }

    public int releaseExpired() {
        int released = 0;
        String findSql = "SELECT reservationId, productId, quantity, storeId FROM ReservationItem " +
                "WHERE reservationStatus='ACTIVE' AND expiresAt <= CURRENT_TIMESTAMP FOR UPDATE";
        try (Connection connection = DriverManager.getConnection(dbUrl)) {
            connection.setAutoCommit(false);
            try {
                ArrayList<String[]> expired = new ArrayList<>();
                ArrayList<StockHold> holds = new ArrayList<>();
                try (PreparedStatement find = connection.prepareStatement(findSql);
                     ResultSet rows = find.executeQuery()) {
                    while (rows.next()) {
                        expired.add(new String[]{rows.getString("reservationId"), rows.getString("productId")});
                        holds.add(new StockHold(rows.getString("productId"), rows.getInt("quantity"),
                                rows.getString("storeId")));
                    }
                }
                restoreHolds(connection, holds);
                try (PreparedStatement mark = connection.prepareStatement(
                        "UPDATE ReservationItem SET reservationStatus='EXPIRED' " +
                                "WHERE reservationId=? AND productId=? AND reservationStatus='ACTIVE'")) {
                    for (String[] item : expired) {
                        mark.setString(1, item[0]);
                        mark.setString(2, item[1]);
                        released += mark.executeUpdate();
                    }
                }
                connection.commit();
                return released;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not release expired reservations", e);
        }
    }

    private static void restoreHolds(Connection connection, List<StockHold> holds) throws SQLException {
        try (PreparedStatement restoreProduct = connection.prepareStatement(
                     "UPDATE ProductTable SET inStock=inStock+? WHERE productID=?");
             PreparedStatement restoreStore = connection.prepareStatement(
                     "UPDATE StoreStock SET inStock=inStock+? WHERE storeId=? AND productId=?")) {
            for (StockHold hold : holds) {
                restoreProduct.setInt(1, hold.quantity());
                restoreProduct.setString(2, hold.productId());
                if (restoreProduct.executeUpdate() != 1) {
                    throw new SQLException("Could not restore product stock " + hold.productId());
                }
                // Older reservations did not record a branch. Return those units to
                // Central so the branch totals continue to match the aggregate stock.
                restoreStore.setInt(1, hold.quantity());
                restoreStore.setString(2, hold.storeId() == null ? "CENTRAL" : hold.storeId());
                restoreStore.setString(3, hold.productId());
                if (restoreStore.executeUpdate() != 1) {
                    throw new SQLException("Could not restore store stock " + hold.productId());
                }
            }
        }
    }

    public List<ReservationInfo> listActive() {
        ArrayList<ReservationInfo> active = new ArrayList<>();
        String sql = "SELECT reservationId, username, productId, quantity, expiresAt, reservationStatus, storeId " +
                "FROM ReservationItem WHERE reservationStatus='ACTIVE' ORDER BY expiresAt";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                active.add(new ReservationInfo(rows.getString("reservationId"),
                        rows.getString("username"), rows.getString("productId"),
                        rows.getInt("quantity"), rows.getTimestamp("expiresAt").toLocalDateTime(),
                        rows.getString("reservationStatus"), rows.getString("storeId")));
            }
            return List.copyOf(active);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not list reservations", e);
        }
    }

    @Override
    public void close() {
        expiryWorker.shutdownNow();
    }
}
