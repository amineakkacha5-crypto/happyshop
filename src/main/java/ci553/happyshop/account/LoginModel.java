package ci553.happyshop.account;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Login and first-run account setup, exposed as observable model events. */
public class LoginModel {
    public record Result(AccountUser user, String message) {}

    private final UserRepository users;
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);

    public LoginModel(UserRepository users) {
        this.users = users;
    }

    public void addPropertyChangeListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(listener);
    }

    public boolean needsInitialManager() {
        try {
            return !users.hasManager();
        } catch (RuntimeException e) {
            publish(new Result(null, "Could not read accounts: " + rootMessage(e)));
            return false;
        }
    }

    public void login(String username, char[] password) {
        try {
            Optional<AccountUser> account = users.authenticate(username, password);
            publish(account.map(user -> new Result(user, "Signed in."))
                    .orElseGet(() -> new Result(null, "Username or password is incorrect.")));
        } catch (RuntimeException e) {
            publish(new Result(null, "Sign in failed: " + rootMessage(e)));
        } finally {
            if (password != null) {
                java.util.Arrays.fill(password, '\0');
            }
        }
    }

    public void continueAsGuest() {
        publish(new Result(new AccountUser("guest-" + UUID.randomUUID(), UserRole.CUSTOMER),
                "Continuing as guest."));
    }

    public void registerCustomer(String username, char[] password) {
        try {
            users.createUser(username, password, UserRole.CUSTOMER);
            String normalized = username.trim().toLowerCase(Locale.ROOT);
            publish(new Result(new AccountUser(normalized, UserRole.CUSTOMER),
                    "Customer account created."));
        } catch (RuntimeException e) {
            publish(new Result(null, rootMessage(e)));
        } finally {
            if (password != null) {
                java.util.Arrays.fill(password, '\0');
            }
        }
    }

    public void createInitialManager(String username, char[] password) {
        try {
            if (!users.createInitialManager(username, password)) {
                publish(new Result(null, "An account already exists. Sign in as a manager to add users."));
                return;
            }
            String normalized = username.trim().toLowerCase(java.util.Locale.ROOT);
            publish(new Result(new AccountUser(normalized, UserRole.MANAGER),
                    "Manager account created."));
        } catch (RuntimeException e) {
            publish(new Result(null, rootMessage(e)));
        } finally {
            if (password != null) {
                java.util.Arrays.fill(password, '\0');
            }
        }
    }

    private void publish(Result result) {
        changes.firePropertyChange("result", null, result);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? "Unexpected error" : current.getMessage();
    }
}
