package com.luminous.repository.notification;

import com.luminous.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Integer> {

    List<Notification> findByUserIdOrderByCreatedAtDesc(Integer userId);

    long countByUserId(Integer userId);

    long countByUserIdAndIsReadFalse(Integer userId);

    /** Su kien chung cua shop (scope ADMIN), moi nhat truoc. */
    List<Notification> findByScopeOrderByCreatedAtDesc(String scope);

    long countByScopeAndIsReadFalse(String scope);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.userId = :userId AND n.isRead = false")
    int markAllRead(@Param("userId") Integer userId);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.scope = :scope AND n.isRead = false")
    int markAllReadByScope(@Param("scope") String scope);

    /** Xoa nhieu thong bao ca nhan, chi xoa dung thong bao cua tai khoan do. */
    long deleteByIdInAndUserId(List<Integer> ids, Integer userId);

    /** Xoa nhieu su kien chung cua shop, chi xoa dong scope ADMIN. */
    long deleteByIdInAndScope(List<Integer> ids, String scope);
}
