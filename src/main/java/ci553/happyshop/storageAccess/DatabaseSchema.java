package ci553.happyshop.storageAccess;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Applies additive schema changes without deleting the user's existing data. */
public final class DatabaseSchema {
    private DatabaseSchema() {}

    public static void initialize() throws SQLException {
        String url = DatabaseRWCreator.dbURL + ";create=true";
        try (Connection connection = DriverManager.getConnection(url)) {
            boolean createdProducts = createTableIfMissing(connection,
                    "CREATE TABLE ProductTable(" +
                            "productID CHAR(4) PRIMARY KEY," +
                            "description VARCHAR(100) NOT NULL," +
                            "unitPrice DECIMAL(12,2) NOT NULL CHECK (unitPrice >= 0)," +
                            "image VARCHAR(100)," +
                            "inStock INT NOT NULL CHECK (inStock >= 0))");
            if (createdProducts) {
                seedProducts(connection);
            }

            createTableIfMissing(connection,
                    "CREATE TABLE ShopUser(" +
                            "username VARCHAR(64) PRIMARY KEY," +
                            "passwordSalt VARCHAR(64) NOT NULL," +
                            "passwordHash VARCHAR(128) NOT NULL," +
                            "userRole VARCHAR(20) NOT NULL," +
                            "enabled SMALLINT NOT NULL CHECK (enabled IN (0,1)))");
            createTableIfMissing(connection,
                    "CREATE TABLE ReservationItem(" +
                            "reservationId VARCHAR(36) NOT NULL," +
                            "username VARCHAR(64) NOT NULL," +
                            "productId CHAR(4) NOT NULL," +
                            "quantity INT NOT NULL CHECK (quantity > 0)," +
                            "expiresAt TIMESTAMP NOT NULL," +
                            "reservationStatus VARCHAR(16) NOT NULL," +
                            "PRIMARY KEY (reservationId, productId))");
            createTableIfMissing(connection,
                    "CREATE TABLE ShopPayment(" +
                            "paymentId VARCHAR(36) PRIMARY KEY," +
                            "username VARCHAR(64) NOT NULL," +
                            "orderId INT NOT NULL," +
                            "amount DECIMAL(12,2) NOT NULL CHECK (amount >= 0)," +
                            "paymentStatus VARCHAR(16) NOT NULL," +
                            "paymentMethod VARCHAR(32) NOT NULL," +
                            "createdAt TIMESTAMP NOT NULL)");
        }
    }

    private static boolean createTableIfMissing(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
            return true;
        } catch (SQLException e) {
            if ("X0Y32".equals(e.getSQLState())) {
                return false;
            }
            throw e;
        }
    }

    private static void seedProducts(Connection connection) throws SQLException {
        String[][] products = {
                {"0001", "40 inch TV", "269.00", "0001.jpg"},
                {"0002", "DAB Radio", "29.99", "0002.jpg"},
                {"0003", "Toaster", "19.99", "0003.jpg"},
                {"0004", "Watch", "29.99", "0004.jpg"},
                {"0005", "Digital Camera", "89.99", "0005.jpg"},
                {"0006", "i Watch", "100.00", "0006.jpg"},
                {"0007", "USB Drive", "6.99", "0007.jpg"},
                {"0008", "USB2 Drive", "7.99", "0008.jpg"},
                {"0009", "USB3 Drive", "8.99", "0009.jpg"},
                {"0010", "USB-C Cable", "9.99", "0010.jpg"},
                {"0011", "Type C Drive", "10.99", "0011.jpg"},
                {"0012", "San USB Drive", "10.99", "0012.jpg"}
        };
        try (Statement statement = connection.createStatement()) {
            for (String[] product : products) {
                statement.executeUpdate("INSERT INTO ProductTable VALUES ('" + product[0] + "','" +
                        product[1] + "'," + product[2] + ",'" + product[3] + "',100)");
            }
        }
    }
}
