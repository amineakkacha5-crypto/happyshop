package ci553.happyshop.collection;

import ci553.happyshop.catalogue.PickupStore;
import ci553.happyshop.storageAccess.DatabaseRWCreator;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Persists pickup references and collection windows for completed checkouts. */
public class CollectionOrderRepository {
    private final String dbUrl = DatabaseRWCreator.dbURL;

    public String newReference() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
    }

    public void create(int orderId, PickupStore store, String username, String reference,
                       String reservationId, LocalDateTime createdAt, LocalDateTime collectBy) {
        String sql = "INSERT INTO CollectionOrder(orderId, storeId, username, collectionReference, " +
                "reservationId, createdAt, collectBy, collectionStatus) VALUES (?, ?, ?, ?, ?, ?, ?, 'ORDERED')";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, orderId);
            statement.setString(2, store.id());
            statement.setString(3, username);
            statement.setString(4, reference);
            statement.setString(5, reservationId);
            statement.setTimestamp(6, Timestamp.valueOf(createdAt));
            statement.setTimestamp(7, Timestamp.valueOf(collectBy));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save the collection details", e);
        }
    }

    public CollectionOrderInfo findByReference(String reference) {
        String sql = selectColumns() + " WHERE c.collectionReference=?";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, reference == null ? "" : reference.trim().toUpperCase(Locale.ROOT));
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? map(row) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not find that collection reference", e);
        }
    }

    public CollectionOrderInfo findByOrderId(int orderId) {
        String sql = selectColumns() + " WHERE c.orderId=?";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, orderId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? map(row) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read collection details", e);
        }
    }

    public boolean setStatus(int orderId, String expectedStatus, String nextStatus) {
        String sql = "UPDATE CollectionOrder SET collectionStatus=? WHERE orderId=? AND collectionStatus=?";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, nextStatus);
            statement.setInt(2, orderId);
            statement.setString(3, expectedStatus);
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not update collection status", e);
        }
    }

    public boolean cancel(int orderId) {
        return setStatus(orderId, "ORDERED", "CANCELLED");
    }

    /** Removes checkout records whose reservation expired before the checkout committed. */
    public List<Integer> cancelUncompletedCheckouts() {
        ArrayList<Integer> cancelled = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(dbUrl)) {
            connection.setAutoCommit(false);
            try (PreparedStatement find = connection.prepareStatement(
                    "SELECT c.orderId FROM CollectionOrder c WHERE c.collectionStatus='ORDERED' " +
                            "AND NOT EXISTS (SELECT 1 FROM ReservationItem r WHERE r.reservationId=c.reservationId " +
                            "AND r.reservationStatus='ACTIVE') " +
                            "AND NOT EXISTS (SELECT 1 FROM ReservationItem r WHERE r.reservationId=c.reservationId " +
                            "AND r.reservationStatus='COMPLETED')");
                 ResultSet rows = find.executeQuery();
                 PreparedStatement mark = connection.prepareStatement(
                         "UPDATE CollectionOrder SET collectionStatus='CANCELLED' WHERE orderId=? " +
                                 "AND collectionStatus='ORDERED'")) {
                ArrayList<Integer> candidates = new ArrayList<>();
                while (rows.next()) candidates.add(rows.getInt(1));
                for (int orderId : candidates) {
                    mark.setInt(1, orderId);
                    if (mark.executeUpdate() == 1) cancelled.add(orderId);
                }
                connection.commit();
                return List.copyOf(cancelled);
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not clean up incomplete checkouts", e);
        }
    }

    public List<CollectionOrderInfo> listOpen() {
        ArrayList<CollectionOrderInfo> orders = new ArrayList<>();
        String sql = selectColumns() + " WHERE c.collectionStatus NOT IN ('COLLECTED','EXPIRED','CANCELLED') " +
                "ORDER BY c.collectBy";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) orders.add(map(rows));
            return List.copyOf(orders);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not list open collections", e);
        }
    }

    /** Expires ready orders and restores their completed store reservations in one transaction. */
    public List<Integer> expireOverdue() {
        ArrayList<Integer> expiredOrders = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(dbUrl)) {
            connection.setAutoCommit(false);
            try {
                ArrayList<String[]> due = new ArrayList<>();
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT orderId, reservationId FROM CollectionOrder WHERE collectionStatus=" +
                                "'READY_FOR_COLLECTION' AND collectBy<=CURRENT_TIMESTAMP FOR UPDATE");
                     ResultSet rows = select.executeQuery()) {
                    while (rows.next()) due.add(new String[]{rows.getString(1), rows.getString(2)});
                }
                try (PreparedStatement getItems = connection.prepareStatement(
                             "SELECT productId, quantity, storeId FROM ReservationItem " +
                                     "WHERE reservationId=? AND reservationStatus='COMPLETED' FOR UPDATE");
                     PreparedStatement restoreProduct = connection.prepareStatement(
                             "UPDATE ProductTable SET inStock=inStock+? WHERE productID=?");
                     PreparedStatement restoreStore = connection.prepareStatement(
                             "UPDATE StoreStock SET inStock=inStock+? WHERE storeId=? AND productId=?");
                     PreparedStatement releaseReservation = connection.prepareStatement(
                             "UPDATE ReservationItem SET reservationStatus='EXPIRED' " +
                                     "WHERE reservationId=? AND reservationStatus='COMPLETED'");
                     PreparedStatement expireOrder = connection.prepareStatement(
                             "UPDATE CollectionOrder SET collectionStatus='EXPIRED' WHERE orderId=? " +
                                     "AND collectionStatus='READY_FOR_COLLECTION'")) {
                    for (String[] order : due) {
                        getItems.setString(1, order[1]);
                        try (ResultSet items = getItems.executeQuery()) {
                            while (items.next()) {
                                int quantity = items.getInt("quantity");
                                String productId = items.getString("productId");
                                String storeId = items.getString("storeId");
                                restoreProduct.setInt(1, quantity);
                                restoreProduct.setString(2, productId);
                                restoreProduct.executeUpdate();
                                if (storeId != null) {
                                    restoreStore.setInt(1, quantity);
                                    restoreStore.setString(2, storeId);
                                    restoreStore.setString(3, productId);
                                    restoreStore.executeUpdate();
                                }
                            }
                        }
                        releaseReservation.setString(1, order[1]);
                        releaseReservation.executeUpdate();
                        expireOrder.setInt(1, Integer.parseInt(order[0]));
                        if (expireOrder.executeUpdate() == 1) expiredOrders.add(Integer.parseInt(order[0]));
                    }
                }
                connection.commit();
                return List.copyOf(expiredOrders);
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not expire overdue collections", e);
        }
    }

    private static String selectColumns() {
        return "SELECT c.orderId, c.storeId, s.displayName, c.username, c.collectionReference, " +
                "c.reservationId, c.createdAt, c.collectBy, c.collectionStatus " +
                "FROM CollectionOrder c JOIN PickupStore s ON s.storeId=c.storeId";
    }

    private static CollectionOrderInfo map(ResultSet row) throws SQLException {
        return new CollectionOrderInfo(row.getInt("orderId"), row.getString("storeId"),
                row.getString("displayName"), row.getString("username"),
                row.getString("collectionReference"), row.getString("reservationId"),
                row.getTimestamp("createdAt").toLocalDateTime(), row.getTimestamp("collectBy").toLocalDateTime(),
                row.getString("collectionStatus"));
    }
}
