package com.ecom360.tenant.domain.repository;

import com.ecom360.tenant.domain.model.BusinessFeatureOverride;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BusinessFeatureOverrideRepository
    extends JpaRepository<BusinessFeatureOverride, UUID> {

  List<BusinessFeatureOverride> findByBusinessId(UUID businessId);

  Optional<BusinessFeatureOverride> findByBusinessIdAndFeatureKey(
      UUID businessId, String featureKey);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from BusinessFeatureOverride o where o.businessId = :businessId")
  void deleteByBusinessId(@Param("businessId") UUID businessId);
}
