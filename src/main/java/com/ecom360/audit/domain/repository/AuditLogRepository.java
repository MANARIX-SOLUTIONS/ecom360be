package com.ecom360.audit.domain.repository;

import com.ecom360.audit.domain.model.AuditLog;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
  Page<AuditLog> findByBusinessIdOrderByCreatedAtDesc(UUID bId, Pageable p);

  Page<AuditLog> findByBusinessIdAndEntityTypeOrderByCreatedAtDesc(UUID bId, String t, Pageable p);

  Page<AuditLog> findByBusinessIdAndUserIdOrderByCreatedAtDesc(UUID bId, UUID uId, Pageable p);

  /** Platform admin: all audit logs across businesses */
  Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable p);

  Page<AuditLog> findByRequestIdOrderByCreatedAtDesc(String requestId, Pageable p);

  @Query(
      """
      SELECT a FROM AuditLog a
      WHERE (:businessId IS NULL OR a.businessId = :businessId)
        AND (:entityType IS NULL OR a.entityType = :entityType)
        AND (:userId IS NULL OR a.userId = :userId)
        AND (:action IS NULL OR a.action = :action)
        AND (:requestId IS NULL OR a.requestId = :requestId)
        AND (CAST(:from AS timestamp) IS NULL OR a.createdAt >= :from)
        AND (CAST(:to AS timestamp) IS NULL OR a.createdAt <= :to)
      ORDER BY a.createdAt DESC
      """)
  Page<AuditLog> searchForAdmin(
      @Param("businessId") UUID businessId,
      @Param("entityType") String entityType,
      @Param("userId") UUID userId,
      @Param("action") String action,
      @Param("requestId") String requestId,
      @Param("from") Instant from,
      @Param("to") Instant to,
      Pageable pageable);
}
