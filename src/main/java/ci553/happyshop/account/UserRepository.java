package ci553.happyshop.account;

import ci553.happyshop.storageAccess.DatabaseRWCreator;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Persists local application accounts. Passwords are stored only as salted hashes. */
public class UserRepository {
    private final String dbUrl = DatabaseRWCreator.dbURL;

    public int countUsers() {
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM ShopUser");
             ResultSet results = statement.executeQuery()) {
            return results.next() ? results.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read user accounts", e);
        }
    }

    public boolean hasManager() {
        String sql = "SELECT COUNT(*) FROM ShopUser WHERE userRole='MANAGER' AND enabled=1";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            return results.next() && results.getInt(1) > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not check manager accounts", e);
        }
    }

    public Optional<AccountUser> authenticate(String username, char[] password) {
        String normalized = normalizeUsername(username);
        String sql = "SELECT passwordSalt, passwordHash, userRole FROM ShopUser " +
                "WHERE username = ? AND enabled = 1";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalized);
            try (ResultSet results = statement.executeQuery()) {
                if (!results.next() || !PasswordHasher.matches(password,
                        results.getString("passwordSalt"), results.getString("passwordHash"))) {
                    return Optional.empty();
                }
                return Optional.of(new AccountUser(normalized,
                        UserRole.valueOf(results.getString("userRole"))));
            }
        } catch (SQLException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not authenticate user", e);
        }
    }

    public boolean createInitialManager(String username, char[] password) {
        if (hasManager()) {
            return false;
        }
        createUser(username, password, UserRole.MANAGER);
        return true;
    }

    public void createUser(String username, char[] password, UserRole role) {
        String normalized = normalizeUsername(username);
        if (role == null) {
            throw new IllegalArgumentException("Select an account role.");
        }
        validateCredentials(normalized, password);
        PasswordHasher.Hash hash = PasswordHasher.hash(password);
        String sql = "INSERT INTO ShopUser(username, passwordSalt, passwordHash, userRole, enabled) " +
                "VALUES (?, ?, ?, ?, 1)";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalized);
            statement.setString(2, hash.salt());
            statement.setString(3, hash.value());
            statement.setString(4, role.name());
            statement.executeUpdate();
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                throw new IllegalArgumentException("That username is already in use.");
            }
            throw new IllegalStateException("Could not create user account", e);
        }
    }

    public List<AccountUser> listUsers() {
        ArrayList<AccountUser> users = new ArrayList<>();
        String sql = "SELECT username, userRole FROM ShopUser WHERE enabled = 1 ORDER BY username";
        try (Connection connection = DriverManager.getConnection(dbUrl);
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            while (results.next()) {
                users.add(new AccountUser(results.getString("username"),
                        UserRole.valueOf(results.getString("userRole"))));
            }
            return List.copyOf(users);
        } catch (SQLException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not list user accounts", e);
        }
    }

    private static void validateCredentials(String username, char[] password) {
        if (username.length() < 3 || username.length() > 64 ||
                !username.matches("[a-z0-9._-]+")) {
            throw new IllegalArgumentException("Username must be 3–64 letters, digits, dots, underscores, or hyphens.");
        }
        if (password == null || password.length < 8) {
            throw new IllegalArgumentException("Password must contain at least 8 characters.");
        }
    }

    private static String normalizeUsername(String username) {
        if (username == null) {
            throw new IllegalArgumentException("Enter a username.");
        }
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
