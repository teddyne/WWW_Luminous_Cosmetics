package com.luminous.repository.returns;

import com.luminous.model.ReturnRequestMedia;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReturnRequestMediaRepository extends JpaRepository<ReturnRequestMedia, Integer> {

    List<ReturnRequestMedia> findByRequestIdOrderByIdAsc(Integer requestId);
}
