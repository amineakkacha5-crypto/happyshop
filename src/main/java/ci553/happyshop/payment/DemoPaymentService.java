package ci553.happyshop.payment;

import java.math.BigDecimal;

/** Predictable payment simulator for coursework demonstrations. */
public class DemoPaymentService implements PaymentService {
    @Override
    public PaymentResult authorize(String username, BigDecimal amount, String method) {
        if (username == null || username.isBlank() || amount == null || amount.signum() <= 0) {
            return PaymentResult.declined(amount == null ? BigDecimal.ZERO : amount,
                    method == null ? "DEMO" : method);
        }
        String safeMethod = method == null || method.isBlank() ? "DEMO_APPROVED" : method;
        return safeMethod.equals("DEMO_DECLINED")
                ? PaymentResult.declined(amount, safeMethod)
                : PaymentResult.approved(amount, safeMethod);
    }
}
