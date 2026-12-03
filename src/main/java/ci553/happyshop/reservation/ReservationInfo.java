package ci553.happyshop.reservation;

import java.time.LocalDateTime;

public record ReservationInfo(String reservationId, String username,
                              String productId, int quantity,
                              LocalDateTime expiresAt, String status, String storeId) {
    public ReservationInfo(String reservationId, String username, String productId, int quantity,
                           LocalDateTime expiresAt, String status) {
        this(reservationId, username, productId, quantity, expiresAt, status, null);
    }
}
