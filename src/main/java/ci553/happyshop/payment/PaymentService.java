package ci553.happyshop.payment;

import java.math.BigDecimal;

/** Payment boundary. The supplied implementation is a simulator, not a gateway. */
public interface PaymentService {
    PaymentResult authorize(String username, BigDecimal amount, String method);
}
