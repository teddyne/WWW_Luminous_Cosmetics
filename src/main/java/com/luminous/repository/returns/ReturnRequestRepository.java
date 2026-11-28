package com.luminous.repository.returns;

import com.luminous.model.ReturnRequest;
import com.luminous.model.enums.ReturnRequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, Integer> {

    Optional<ReturnRequest> findTopByOrderIdAndStatus(Integer orderId, ReturnRequestStatus status);

    Optional<ReturnRequest> findTopByOrderIdOrderByCreatedAtDesc(Integer orderId);

    List<ReturnRequest> findByOrderIdOrderByCreatedAtDesc(Integer orderId);

    Page<ReturnRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<ReturnRequest> findByStatusOrderByCreatedAtDesc(ReturnRequestStatus status, Pageable pageable);

    long countByStatus(ReturnRequestStatus status);
}
