package com.luminous.repository.order;

import com.luminous.model.OrderVoucher;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OrderVoucherRepository extends JpaRepository<OrderVoucher, Integer> {

    /** Voucher da dung cho 1 don (de tra lai luot dung khi huy / tru lai khi mo lai don). */
    List<OrderVoucher> findByOrder_Id(Integer orderId);
}
