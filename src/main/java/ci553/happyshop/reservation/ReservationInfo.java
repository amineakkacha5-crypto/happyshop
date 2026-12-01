package ci553.happyshop.reservation;

import java.time.LocalDateTime;

public record ReservationInfo(String reservationId, String username,
                              String productId, int quantity,
                              LocalDateTime expiresAt, String status) {}
