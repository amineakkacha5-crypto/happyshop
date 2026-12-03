# HappyShop

HappyShop is a JavaFX supermarket demo with customer, picker, warehouse, and manager clients. It uses Derby for local data and Maven for dependency management.

## Run

Open the project in IntelliJ and run `ci553.happyshop.Launcher` (or run `mvn javafx:run` from the project directory). On first startup the app creates its Derby database and tables without deleting existing data. The welcome screen lets customers continue as a guest, sign in, or create a customer account. A first-manager setup option appears whenever no manager account exists.

The manager can create customer, picker, warehouse, and additional manager accounts. Customer registration creates a customer account and signs the customer in. Guest sessions are temporary and are not saved as user accounts. Passwords are stored as salted PBKDF2 hashes. Customers, pickers, and warehouse staff can sign out to return to the welcome screen.

Signing in as a manager opens a full demo workspace: the manager dashboard, a guest customer window, the live orders dashboard, and the warehouse client. Signing out or closing the manager window closes the companion workspace windows.

## Features

- Search from one field by product ID or description, with clear availability, prices, and item details.
- Choose a pickup branch before shopping. Product availability and trolley quantities reflect that branch.
- Organized trolley rows with per-item quantity controls, removal, a running subtotal, and stock limits.
- Stock-safe checkout that reports shortages while preserving the trolley.
- Click & Collect checkout with a unique collection reference, a seven-day pickup window, and a ten-minute stock hold while payment is completed.
- Picker workflow for claiming orders, preparing them, and marking them ready; manager or picker can verify the reference at handover.
- Overdue ready orders expire automatically and return their stock to the pickup branch.
- Simulated approve/decline payment options. No real payment gateway or card data is used.
- Manager dashboard for accounts, low stock, orders, demo sales, and active reservations.
- Property change notifications for customer, login, picker, and order state updates.
- Optional ambient background music, button and notification sounds, and persistent light, dark, or colourful themes.

Open **Sound & appearance** on the welcome screen or **Settings** in a client window to change these preferences. Music and sound effects start disabled; themes and audio choices are saved for the next launch.

## Data location

By default, the database and app data folders are kept under the project directory, regardless of the process working directory. Set the Java system property `happyshop.data.dir` to choose another data root, or `happyshop.db.path` to choose a Derby database path.

Existing product data is preserved. Do not run `SetDatabase` if you want to keep an existing database; that setup utility is intended only for manually recreating sample data.

On first Click & Collect startup, three demo branches (Central, North, and South) are added. Existing aggregate product stock is distributed across those branches without changing the total. The branch names and initial split are sample data and can be edited in `DatabaseSchema` for a real deployment.

## Build

The project targets Java 25 and JavaFX 25. Build from IntelliJ or with Maven:

```text
mvn compile
```
