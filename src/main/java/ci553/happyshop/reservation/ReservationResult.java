package ci553.happyshop.reservation;

import ci553.happyshop.catalogue.Product;
import java.time.LocalDateTime;
import java.util.List;

public record ReservationResult(boolean successful, String reservationId,
                                LocalDateTime expiresAt, List<Product> unavailable,
                                String message) {
    public ReservationResult {
        unavailable = unavailable == null ? List.of() : List.copyOf(unavailable);
    }
}
