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
                            "storeId VARCHAR(20)," +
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

            ensureColumn(connection, "RESERVATIONITEM", "STOREID",
                    "ALTER TABLE ReservationItem ADD COLUMN storeId VARCHAR(20)");
            createTableIfMissing(connection,
                    "CREATE TABLE PickupStore(" +
                            "storeId VARCHAR(20) PRIMARY KEY," +
                            "displayName VARCHAR(80) NOT NULL," +
                            "area VARCHAR(80) NOT NULL," +
                            "active SMALLINT NOT NULL CHECK (active IN (0,1)))");
            createTableIfMissing(connection,
                    "CREATE TABLE StoreStock(" +
                            "storeId VARCHAR(20) NOT NULL," +
                            "productId CHAR(4) NOT NULL," +
                            "inStock INT NOT NULL CHECK (inStock >= 0)," +
                            "PRIMARY KEY (storeId, productId))");
            createTableIfMissing(connection,
                    "CREATE TABLE CollectionOrder(" +
                            "orderId INT PRIMARY KEY," +
                            "storeId VARCHAR(20) NOT NULL," +
                            "username VARCHAR(64) NOT NULL," +
                            "collectionReference VARCHAR(12) NOT NULL UNIQUE," +
                            "reservationId VARCHAR(36) NOT NULL," +
                            "createdAt TIMESTAMP NOT NULL," +
                            "collectBy TIMESTAMP NOT NULL," +
                            "collectionStatus VARCHAR(24) NOT NULL)");
            ensurePickupStores(connection);
            seedStoreStock(connection);
        }
    }

    private static void ensureColumn(Connection connection, String table, String column,
                                     String alterSql) throws SQLException {
        try (var columns = connection.getMetaData().getColumns(null, null, table, column)) {
            if (columns.next()) return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(alterSql);
        }
    }

    private static void ensurePickupStores(Connection connection) throws SQLException {
        String[][] stores = {
                {"CENTRAL", "Central Demo Store", "Central"},
                {"NORTH", "North Demo Store", "North"},
                {"SOUTH", "South Demo Store", "South"}
        };
        try (Statement statement = connection.createStatement()) {
            for (String[] store : stores) {
                try {
                    statement.executeUpdate("INSERT INTO PickupStore VALUES ('" + store[0] + "','" +
                            store[1] + "','" + store[2] + "',1)");
                } catch (SQLException e) {
                    if (!"23505".equals(e.getSQLState())) throw e;
                }
            }
        }
    }

    /** Split existing aggregate stock across demo branches without changing the total. */
    private static void seedStoreStock(Connection connection) throws SQLException {
        try (Statement count = connection.createStatement();
             var result = count.executeQuery("SELECT COUNT(*) FROM StoreStock")) {
            if (result.next() && result.getInt(1) > 0) return;
        }
        try (Statement products = connection.createStatement();
             var rows = products.executeQuery("SELECT productID, inStock FROM ProductTable");
             var insert = connection.prepareStatement(
                     "INSERT INTO StoreStock(storeId, productId, inStock) VALUES (?, ?, ?)")) {
            while (rows.next()) {
                int total = rows.getInt("inStock");
                int central = total / 2;
                int north = total * 3 / 10;
                int south = total - central - north;
                insert.setString(1, "CENTRAL");
                insert.setString(2, rows.getString("productID"));
                insert.setInt(3, central);
                insert.addBatch();
                insert.setString(1, "NORTH");
                insert.setString(2, rows.getString("productID"));
                insert.setInt(3, north);
                insert.addBatch();
                insert.setString(1, "SOUTH");
                insert.setString(2, rows.getString("productID"));
                insert.setInt(3, south);
                insert.addBatch();
            }
            insert.executeBatch();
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
