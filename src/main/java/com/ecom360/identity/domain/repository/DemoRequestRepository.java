package com.ecom360.identity.domain.repository;

import com.ecom360.identity.domain.model.DemoRequest;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface DemoRequestRepository extends JpaRepository<DemoRequest, UUID> {

  Page<DemoRequest> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

  Page<DemoRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);

  boolean existsByEmailAndStatus(String email, String status);

  long countByStatus(String status);

  @Query(
      """
      SELECT d FROM DemoRequest d
      WHERE (:status IS NULL OR d.status = :status)
        AND (:q IS NULL OR :q = ''
          OR LOWER(d.businessName) LIKE LOWER(CONCAT('%', :q, '%'))
          OR LOWER(d.fullName) LIKE LOWER(CONCAT('%', :q, '%'))
          OR LOWER(d.email) LIKE LOWER(CONCAT('%', :q, '%')))
      ORDER BY d.createdAt DESC
      """)
  Page<DemoRequest> search(@Param("status") String status, @Param("q") String q, Pageable pageable);
}
