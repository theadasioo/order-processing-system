package pl.mateusz.orderprocessing.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID>{
    Optional<Order> findByIdAndUserId(UUID id, Long userId);
    Page<Order> findAllByUserId(Long userId, Pageable pageable);
}
