package pl.mateusz.orderprocessing.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.mateusz.orderprocessing.order.dto.CreateOrderRequest;
import pl.mateusz.orderprocessing.order.dto.OrderItemRequest;
import pl.mateusz.orderprocessing.outbox.OutboxEventRepository;
import pl.mateusz.orderprocessing.product.Product;
import pl.mateusz.orderprocessing.product.ProductRepository;
import pl.mateusz.orderprocessing.user.Role;
import pl.mateusz.orderprocessing.user.User;
import pl.mateusz.orderprocessing.user.UserRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;


@SpringBootTest
@Testcontainers
public class OrderOutboxAtomicityIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>();

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private OrderService orderService;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private UserRepository userRepository;

    private Long userId;
    private Long productId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder()
                .email("tester-" + UUID.randomUUID() + "@test.com")
                .passwordHash("irrelevant")
                .role(Role.CUSTOMER)
                .build());
        userId = user.getId();

        Product product = productRepository.save(Product.builder()
                .name("Test product")
                .price(BigDecimal.TEN)
                .build());
        productId = product.getId();
    }

    @Test
    void createOrder_savesOrderAndOutboxEventTogether() {
        long ordersBefore = orderRepository.count();
        long outboxBefore = outboxEventRepository.count();

        Authentication auth = authenticationFor(userId);
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(productId, 2))
        );

        orderService.createOrder(request, auth);

        assertThat(orderRepository.count()).isEqualTo(ordersBefore + 1);
        assertThat(outboxEventRepository.count()).isEqualTo(outboxBefore + 1);
    }

    @Test
    void createOrder_rollsBackBothTables_whenProductDoesNotExist() {
        long ordersBefore = orderRepository.count();
        long outboxBefore = outboxEventRepository.count();

        Authentication auth = authenticationFor(userId);
        Long nonExistentProductId = -1L;

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(nonExistentProductId, 2))
        );

        assertThatThrownBy(() -> orderService.createOrder(request, auth)).isInstanceOf(RuntimeException.class);

        assertThat(orderRepository.count()).isEqualTo(ordersBefore);
        assertThat(outboxEventRepository.count()).isEqualTo(outboxBefore);
    }

    private Authentication authenticationFor(Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        return new UsernamePasswordAuthenticationToken(
                user.getEmail(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }

}
