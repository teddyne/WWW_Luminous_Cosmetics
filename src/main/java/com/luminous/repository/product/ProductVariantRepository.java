package com.luminous.repository.product;

import com.luminous.model.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Integer> {

    // Tru kho nguyen tu: chi tru khi con du hang; tra ve 0 dong = het hang
    // (2 khach mua mon cuoi cung thi chi 1 nguoi tru duoc). Khong doc-sua-ghi.
    @Modifying
    @Query("UPDATE ProductVariant v SET v.stockQuantity = v.stockQuantity - :qty "
            + "WHERE v.id = :id AND v.stockQuantity >= :qty")
    int decrementStock(@Param("id") Integer id, @Param("qty") int qty);

    // Tra kho nguyen tu khi huy/tra don: cong lai so luong da tru luc dat hang.
    @Modifying
    @Query("UPDATE ProductVariant v SET v.stockQuantity = v.stockQuantity + :qty WHERE v.id = :id")
    int incrementStock(@Param("id") Integer id, @Param("qty") int qty);

    List<ProductVariant> findByProductIdAndIsActiveTrue(Integer productId);

    /** Variant con hang, dang ban, cua 1 danh muc (de chon buoc lich + doi san pham).
     *  Dung JPQL tuong minh thay vi ten method dai, tranh Spring Data doan sai
     *  duong product -> category -> id. */
    @Query("SELECT v FROM ProductVariant v WHERE v.product.category.id = :categoryId "
            + "AND v.isActive = true AND v.stockQuantity > :stock")
    List<ProductVariant> findByProductCategoryIdAndIsActiveTrueAndStockQuantityGreaterThan(
            @Param("categoryId") Integer categoryId, @Param("stock") Integer stock);

    List<ProductVariant> findByProductIdIn(List<Integer> productIds);

    List<ProductVariant> findByProductIdOrderByPriceAsc(Integer productId);

    Optional<ProductVariant> findFirstByProductIdOrderByPriceAsc(Integer productId);

    Optional<ProductVariant> findBySkuIgnoreCase(String sku);

    boolean existsBySkuIgnoreCase(String sku);

    void deleteByProductId(Integer productId);
}
