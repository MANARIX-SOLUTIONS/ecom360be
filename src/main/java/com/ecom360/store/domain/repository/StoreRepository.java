package com.ecom360.store.domain.repository;

import com.ecom360.store.domain.model.Store;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StoreRepository extends JpaRepository<Store, UUID> {
  List<Store> findByBusinessIdAndIsActive(UUID businessId, Boolean isActive);

  List<Store> findByBusinessId(UUID businessId);

  boolean existsByBusinessIdAndName(UUID businessId, String name);

  @Query(
      """
      SELECT s FROM Store s
      WHERE (:q IS NULL OR :q = '' OR LOWER(s.name) LIKE LOWER(CONCAT('%', :q, '%')))
        AND (:active IS NULL OR s.isActive = :active)
      ORDER BY s.createdAt DESC
      """)
  Page<Store> searchAll(@Param("q") String q, @Param("active") Boolean active, Pageable pageable);
}
