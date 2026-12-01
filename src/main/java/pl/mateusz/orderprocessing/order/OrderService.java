package pl.mateusz.orderprocessing.order;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.mateusz.orderprocessing.order.dto.CreateOrderRequest;
import pl.mateusz.orderprocessing.order.dto.OrderItemRequest;
import pl.mateusz.orderprocessing.order.dto.OrderResponse;
import pl.mateusz.orderprocessing.outbox.OutboxEventFactory;
import pl.mateusz.orderprocessing.outbox.OutboxEventRepository;
import pl.mateusz.orderprocessing.product.Product;
import pl.mateusz.orderprocessing.product.ProductNotFoundException;
import pl.mateusz.orderprocessing.product.ProductRepository;
import pl.mateusz.orderprocessing.user.User;
import pl.mateusz.orderprocessing.user.UserRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String AGGREGATE_TYPE = "ORDER";
    private static final String EVENT_TYPE_ORDER_CREATED = "ORDER_CREATED";

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final OutboxEventFactory outboxEventFactory;

    public record OrderCreatedEvent(
            UUID orderId,
            Long userId,
            List<OrderItemEventEntry> items
    ){
    }

    public record OrderItemEventEntry(Long productId, int quantity){
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request, Authentication authentication) {
        Long userId = resolveUserId(authentication);

        List<OrderItem> orderItems = request.items().stream()
                .map(this::toOrderItem)
                .toList();

        BigDecimal total = orderItems.stream()
                .map(item -> item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Order order = Order.builder()
                .userId(userId)
                .status(OrderStatus.PENDING_PAYMENT)
                .totalAmount(total)
                .items(orderItems)
                .build();

        Order saved = orderRepository.save(order);

        OrderCreatedEvent event = new OrderCreatedEvent(
          saved.getId(),
          userId,
          request.items().stream()
                  .map(i -> new OrderItemEventEntry(i.productId(), i.quantity()))
                  .toList()
        );

        outboxEventRepository.save(
                outboxEventFactory.create(AGGREGATE_TYPE, saved.getId(), EVENT_TYPE_ORDER_CREATED, event)
        );

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderForUser(UUID orderId, Authentication authentication) {
        Long userId = resolveUserId(authentication);
        Order order = orderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> getOrdersForUser(Authentication authentication, Pageable pageable) {
        Long userId = resolveUserId(authentication);
        return orderRepository.findAllByUserId(userId, pageable)
                .map(this::toResponse);
    }




    private Long resolveUserId(Authentication authentication) {
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found: " + email));
        return user.getId();
    }

    private OrderItem toOrderItem(OrderItemRequest itemRequest) {
        Product product = productRepository.findById(itemRequest.productId()).
                orElseThrow(() -> new ProductNotFoundException(itemRequest.productId()));

        return OrderItem.builder()
                .productId(product.getId())
                .quantity(itemRequest.quantity())
                .unitPrice(product.getPrice())
                .build();
    }

    private OrderResponse toResponse(Order order) {
        List<OrderResponse.OrderItemView> items = order.getItems().stream()
                .map(i -> new OrderResponse.OrderItemView(i.getProductId(), i.getQuantity(), i.getUnitPrice()))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getStatus(),
                order.getTotalAmount(),
                items,
                order.getCreatedAt()
        );
    }
}
