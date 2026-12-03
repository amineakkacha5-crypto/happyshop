package ci553.happyshop.collection;

import java.time.LocalDateTime;

public record CollectionOrderInfo(int orderId, String storeId, String storeName,
                                  String username, String collectionReference,
                                  String reservationId, LocalDateTime createdAt,
                                  LocalDateTime collectBy, String status) {}
