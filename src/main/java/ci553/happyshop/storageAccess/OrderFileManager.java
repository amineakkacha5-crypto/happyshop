package ci553.happyshop.storageAccess;

import ci553.happyshop.orderManagement.OrderState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * This class manages creation, updating, and relocation of order files.
 * <p>
 * This class is used by the {@code OrderHub} class to manage file-based representation of orders.
 * Each order is stored as a text file in a state-specific folder (e.g., ordered, progressing, or collected).
 * </p>
 *
 * <p>
 * When a new order is created, a file (e.g.,12.txt) is generated and placed in the "ordered" folder.
 * The content of the file follows this structure:
 *  <pre>
 *  OrderId: 12
 *  State: Ordered
 *  OrderedDateTime: 2025-03-11 19:53:45
 *  ProgressingDateTime:
 *  CollectedDateTime:
 *  Items:
 *  0001 apples  x2 (£3.00)
 *  0002 TV      x1 (£999.99)
 *  Total price: £1002.99
 *  </pre>
 * </p>
 *
 * <p>
 * When the order state changes, this class updates the corresponding timestamp and moves the file to the appropriate folder.
 *  1. update state from Ordered to Progressing, (then move the file to progressing folder)
 *  2. update state from Progressing to Collected (then move the file to collected folder)
 * </p>
 */

// Exception handling follows the same approach as DerbyRW.
public class OrderFileManager {

    //Creates a new order file in the specified directory with the given content.
    public static boolean createOrderFile(Path dir, int orderId, String orderDetail) {
        Path path = dir.resolve(orderId + ".txt");
        Path temporary = dir.resolve(orderId + "_" + java.util.UUID.randomUUID() + ".tmp");
        try {
            Files.createDirectories(dir);
            Files.writeString(temporary, orderDetail + System.lineSeparator(), StandardCharsets.UTF_8);
            moveAtomically(temporary, path, false);
            return true;
        } catch (IOException e) {
            try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
            System.err.println("Could not create order file " + path + ": " + e.getMessage());
            return false;
        }
    }

    // Updates the order's state and corresponding timestamp, then moves the order file to the new state folder.
    //Ordered state in orders/ordered
    //Progressing state in orders/progressing
    //Collected state in orders/collected
    public static boolean updateAndMoveOrderFile(int orderId, OrderState newState, Path sourceDir, Path targetDir)  {
        String orderFileName = orderId +".txt";
        Path sourcePath = sourceDir.resolve(orderFileName);
        Path targetPath = targetDir.resolve(orderFileName);
        if (!Files.exists(sourcePath)) {
            System.err.println(sourcePath + " not found");
            return false;
        }
        Path writeDirectory = sourceDir.equals(targetDir) ? sourceDir : targetDir;
        Path temporary = writeDirectory.resolve(orderId + "_" + java.util.UUID.randomUUID() + ".tmp");
        try {
            Files.createDirectories(writeDirectory);
            String updated = updateOrderStateAndTime(Files.readAllLines(sourcePath, StandardCharsets.UTF_8), newState);
            Files.writeString(temporary, updated, StandardCharsets.UTF_8);
            if (sourceDir.equals(targetDir)) {
                moveAtomically(temporary, sourcePath, true);
            } else {
                moveAtomically(temporary, targetPath, false);
                try {
                    Files.delete(sourcePath);
                } catch (IOException e) {
                    Files.deleteIfExists(targetPath);
                    throw e;
                }
            }
            return true;
        } catch (IOException e) {
            try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
            System.err.println(sourcePath + " state update failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Updates the state and timestamp field inside the order file.
     * This method creates a temporary file with the updated content and replaces
     * the original file once updates are complete.
     */
    private static String updateOrderStateAndTime(java.util.List<String> lines, OrderState newState) {
        String now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        StringBuilder updated = new StringBuilder();
        for (String original : lines) {
            String line = original;
            if (line.startsWith("State:")) {
                line = "State: " + newState;
            } else if (newState == OrderState.PROGRESSING && line.startsWith("ProgressingDateTime:")) {
                line = "ProgressingDateTime: " + now;
            } else if (newState == OrderState.READY_FOR_COLLECTION && line.startsWith("ReadyDateTime:")) {
                line = "ReadyDateTime: " + now;
            } else if (newState == OrderState.COLLECTED && line.startsWith("CollectedDateTime:")) {
                line = "CollectedDateTime: " + now;
            }
            updated.append(line).append(System.lineSeparator());
        }
        return updated.toString();
    }

    private static void moveAtomically(Path source, Path target, boolean replace) throws IOException {
        try {
            if (replace) Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            if (replace) Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(source, target);
        }
    }

    //Reads the content of an order file as a single string.
    public static String readOrderFile(Path dir, int orderId) {
        String orderFileName = orderId +".txt";
        Path path = dir.resolve(orderFileName);

        // Check if the file exists before reading
        if (Files.exists(path)) {
            try {
                return String.join("\n", Files.readAllLines(path, StandardCharsets.UTF_8));
            } catch (IOException e) {
                System.out.println("Read file failed: " + path);
                return null;
            }
        } else{
            System.out.println("Order file not found: " + path);
            return null;
        }
    }

    public static boolean deleteOrderFile(Path dir, int orderId) {
        try {
            return Files.deleteIfExists(dir.resolve(orderId + ".txt"));
        } catch (IOException e) {
            System.err.println("Could not delete order " + orderId + ": " + e.getMessage());
            return false;
        }
    }

}
