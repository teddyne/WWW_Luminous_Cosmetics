package com.luminous.repository.order;

import com.luminous.model.OrderEditHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OrderEditHistoryRepository extends JpaRepository<OrderEditHistory, Long> {

    /** Lich su sua don, moi nhat truoc (hien o chi tiet don admin). */
    List<OrderEditHistory> findByOrderIdOrderByCreatedAtDesc(Integer orderId);
}
