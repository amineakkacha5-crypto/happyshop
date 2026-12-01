package ci553.happyshop.payment;

import ci553.happyshop.storageAccess.DatabaseRWCreator;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class PaymentRepository {
    public record PaymentRecord(String paymentId, String username, int orderId,
                                BigDecimal amount, String status, String method,
                                LocalDateTime createdAt) {}

    private final String dbUrl = DatabaseRWCreator.dbURL;

    public void record(PaymentResult payment, String username, int orderId) {
        String sql = "INSERT INTO ShopPayment(paymentId, username, orderId, amount, paymentStatus, paymentMethod, createdAt) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, payment.paymentId());
            statement.setString(2, username);
            statement.setInt(3, orderId);
            statement.setBigDecimal(4, payment.amount());
            statement.setString(5, payment.approved() ? "APPROVED" : "DECLINED");
            statement.setString(6, payment.method());
            statement.setTimestamp(7, Timestamp.valueOf(LocalDateTime.now()));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save payment record", e);
        }
    }

    public BigDecimal approvedTotal() {
        String sql = "SELECT SUM(amount) FROM ShopPayment WHERE paymentStatus='APPROVED'";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            return result.next() && result.getBigDecimal(1) != null
                    ? result.getBigDecimal(1) : BigDecimal.ZERO;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read payment summary", e);
        }
    }

    public List<PaymentRecord> recentPayments(int limit) {
        ArrayList<PaymentRecord> records = new ArrayList<>();
        String sql = "SELECT paymentId, username, orderId, amount, paymentStatus, paymentMethod, createdAt " +
                "FROM ShopPayment ORDER BY createdAt DESC";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next() && records.size() < Math.max(0, limit)) {
                records.add(new PaymentRecord(result.getString("paymentId"),
                        result.getString("username"), result.getInt("orderId"),
                        result.getBigDecimal("amount"), result.getString("paymentStatus"),
                        result.getString("paymentMethod"), result.getTimestamp("createdAt").toLocalDateTime()));
            }
            return List.copyOf(records);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read payment history", e);
        }
    }
}
