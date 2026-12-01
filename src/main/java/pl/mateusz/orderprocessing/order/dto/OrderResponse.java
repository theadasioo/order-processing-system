package pl.mateusz.orderprocessing.order.dto;

import pl.mateusz.orderprocessing.order.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record OrderResponse (
        UUID id,
        OrderStatus status,
        BigDecimal totalAmount,
        List<OrderItemView> items,
        LocalDateTime createdAt
) {
    public record OrderItemView(Long productId, int quantity, BigDecimal unitPrice) {
    }
}
