package com.luminous.repository.order;

import com.luminous.model.RefundHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RefundHistoryRepository extends JpaRepository<RefundHistory, Integer> {

    List<RefundHistory> findByRefundIdOrderByCreatedAtAsc(Integer refundId);
}
