package ci553.happyshop.storageAccess;

import ci553.happyshop.catalogue.PickupStore;
import ci553.happyshop.catalogue.Product;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Store lookup and branch-level inventory queries used by the customer and staff clients. */
public class PickupStoreRepository {
    private final String dbUrl = DatabaseRWCreator.dbURL;

    public List<PickupStore> listStores() {
        ArrayList<PickupStore> stores = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT storeId, displayName, area FROM PickupStore WHERE active=1 ORDER BY displayName");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                stores.add(new PickupStore(rows.getString("storeId"), rows.getString("displayName"),
                        rows.getString("area")));
            }
            return List.copyOf(stores);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load pickup stores", e);
        }
    }

    public int stockAt(String storeId, String productId) {
        String sql = "SELECT inStock FROM StoreStock WHERE storeId=? AND productId=?";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, storeId);
            statement.setString(2, productId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? row.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not check store stock", e);
        }
    }

    public void applyStoreAvailability(String storeId, List<Product> products) {
        if (storeId == null || products == null) return;
        String sql = "SELECT inStock FROM StoreStock WHERE storeId=? AND productId=?";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Product product : products) {
                statement.setString(1, storeId);
                statement.setString(2, product.getProductId());
                try (ResultSet row = statement.executeQuery()) {
                    product.setStockQuantity(row.next() ? row.getInt(1) : 0);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load store availability", e);
        }
    }
}
