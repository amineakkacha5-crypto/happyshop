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
                     PreparedStatement insert = connection.prepareStatement(
                             "INSERT INTO ReservationItem(reservationId, username, productId, quantity, expiresAt, reservationStatus) " +
                                     "VALUES (?, ?, ?, ?, ?, 'ACTIVE')")) {
                    for (Product product : products) {
                        int quantity = product.getOrderedQuantity();
                        if (quantity < 1) {
                            product.setStockQuantity(0);
                            unavailable.add(product);
                            continue;
                        }
                        decrement.setInt(1, quantity);
                        decrement.setString(2, product.getProductId());
                        decrement.setInt(3, quantity);
                        if (decrement.executeUpdate() != 1) {
                            currentStock.setString(1, product.getProductId());
                            try (ResultSet result = currentStock.executeQuery()) {
                                product.setStockQuantity(result.next() ? result.getInt(1) : 0);
                            }
                            unavailable.add(product);
                            continue;
                        }
                        insert.setString(1, reservationId);
                        insert.setString(2, username);
                        insert.setString(3, product.getProductId());
                        insert.setInt(4, quantity);
                        insert.setTimestamp(5, Timestamp.valueOf(expiresAt));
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
            try (PreparedStatement rows = connection.prepareStatement(
                    "SELECT productId, quantity FROM ReservationItem WHERE reservationId=? " +
                            "AND username=? AND reservationStatus='ACTIVE' FOR UPDATE");
                 PreparedStatement restore = connection.prepareStatement(
                         "UPDATE ProductTable SET inStock=inStock+? WHERE productID=?");
                 PreparedStatement mark = connection.prepareStatement(
                         "UPDATE ReservationItem SET reservationStatus='CANCELLED' " +
                                 "WHERE reservationId=? AND username=? AND reservationStatus='ACTIVE'")) {
                rows.setString(1, reservationId);
                rows.setString(2, username);
                try (ResultSet result = rows.executeQuery()) {
                    while (result.next()) {
                        restore.setInt(1, result.getInt("quantity"));
                        restore.setString(2, result.getString("productId"));
                        restore.addBatch();
                    }
                }
                int[] restored = restore.executeBatch();
                mark.setString(1, reservationId);
                mark.setString(2, username);
                int marked = mark.executeUpdate();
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
        String findSql = "SELECT reservationId, productId, quantity FROM ReservationItem " +
                "WHERE reservationStatus='ACTIVE' AND expiresAt <= CURRENT_TIMESTAMP FOR UPDATE";
        try (Connection connection = DriverManager.getConnection(dbUrl)) {
            connection.setAutoCommit(false);
            try (PreparedStatement find = connection.prepareStatement(findSql);
                 ResultSet rows = find.executeQuery();
                 PreparedStatement restore = connection.prepareStatement(
                         "UPDATE ProductTable SET inStock=inStock+? WHERE productID=?");
                 PreparedStatement mark = connection.prepareStatement(
                         "UPDATE ReservationItem SET reservationStatus='EXPIRED' " +
                                 "WHERE reservationId=? AND productId=? AND reservationStatus='ACTIVE'")) {
                while (rows.next()) {
                    restore.setInt(1, rows.getInt("quantity"));
                    restore.setString(2, rows.getString("productId"));
                    restore.executeUpdate();
                    mark.setString(1, rows.getString("reservationId"));
                    mark.setString(2, rows.getString("productId"));
                    released += mark.executeUpdate();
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

    public List<ReservationInfo> listActive() {
        ArrayList<ReservationInfo> active = new ArrayList<>();
        String sql = "SELECT reservationId, username, productId, quantity, expiresAt, reservationStatus " +
                "FROM ReservationItem WHERE reservationStatus='ACTIVE' ORDER BY expiresAt";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                active.add(new ReservationInfo(rows.getString("reservationId"),
                        rows.getString("username"), rows.getString("productId"),
                        rows.getInt("quantity"), rows.getTimestamp("expiresAt").toLocalDateTime(),
                        rows.getString("reservationStatus")));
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
