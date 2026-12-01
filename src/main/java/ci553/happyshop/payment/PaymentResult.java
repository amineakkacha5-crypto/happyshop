package ci553.happyshop.payment;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentResult(String paymentId, boolean approved,
                            BigDecimal amount, String method, String message) {
    public static PaymentResult approved(BigDecimal amount, String method) {
        return new PaymentResult(UUID.randomUUID().toString(), true, amount, method,
                "Demo payment approved.");
    }

    public static PaymentResult declined(BigDecimal amount, String method) {
        return new PaymentResult(UUID.randomUUID().toString(), false, amount, method,
                "Demo payment declined. No order was placed.");
    }
}
