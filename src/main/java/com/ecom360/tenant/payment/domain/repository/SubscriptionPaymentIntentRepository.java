package com.ecom360.tenant.payment.domain.repository;

import com.ecom360.tenant.payment.domain.model.SubscriptionPaymentIntent;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface SubscriptionPaymentIntentRepository
    extends JpaRepository<SubscriptionPaymentIntent, UUID> {

  Optional<SubscriptionPaymentIntent> findByExternalToken(String externalToken);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT i FROM SubscriptionPaymentIntent i WHERE i.id = :id")
  Optional<SubscriptionPaymentIntent> findByIdForUpdate(@Param("id") UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT i FROM SubscriptionPaymentIntent i WHERE i.externalToken = :token")
  Optional<SubscriptionPaymentIntent> findByExternalTokenForUpdate(@Param("token") String token);

  Page<SubscriptionPaymentIntent> findByBusinessIdOrderByCreatedAtDesc(
      UUID businessId, Pageable pageable);

  @Query(
      """
            SELECT i FROM SubscriptionPaymentIntent i
            WHERE i.status = :status AND i.createdAt < :before
            """)
  List<SubscriptionPaymentIntent> findByStatusAndCreatedAtBefore(
      @Param("status") String status, @Param("before") Instant before);

  @Query(
      """
            SELECT i FROM SubscriptionPaymentIntent i
            WHERE (:businessId IS NULL OR i.businessId = :businessId)
              AND (:status IS NULL OR i.status = :status)
              AND (:provider IS NULL OR i.provider = :provider)
              AND (:channel IS NULL OR i.preferredChannel = :channel)
              AND (CAST(:from AS timestamp) IS NULL OR i.createdAt >= :from)
              AND (CAST(:to AS timestamp) IS NULL OR i.createdAt <= :to)
            ORDER BY i.createdAt DESC
            """)
  Page<SubscriptionPaymentIntent> search(
      @Param("businessId") UUID businessId,
      @Param("status") String status,
      @Param("provider") String provider,
      @Param("channel") String channel,
      @Param("from") Instant from,
      @Param("to") Instant to,
      Pageable pageable);

  @Query(
      """
            SELECT COALESCE(SUM(i.amount), 0) FROM SubscriptionPaymentIntent i
            WHERE i.status = :status
              AND i.paidAt IS NOT NULL
              AND i.paidAt >= :from
              AND i.paidAt < :to
            """)
  long sumPaidAmountBetween(
      @Param("status") String status, @Param("from") Instant from, @Param("to") Instant to);

  @Query(
      """
            SELECT COALESCE(SUM(i.amount), 0) FROM SubscriptionPaymentIntent i
            WHERE i.status = :status
              AND i.createdAt >= :from
              AND i.createdAt < :to
            """)
  long sumAmountByStatusCreatedBetween(
      @Param("status") String status, @Param("from") Instant from, @Param("to") Instant to);

  @Query(
      """
            SELECT COUNT(i) FROM SubscriptionPaymentIntent i
            WHERE i.status = :status
              AND i.createdAt >= :from
              AND i.createdAt < :to
            """)
  long countByStatusCreatedBetween(
      @Param("status") String status, @Param("from") Instant from, @Param("to") Instant to);

  @Query(
      """
            SELECT COUNT(i) FROM SubscriptionPaymentIntent i
            WHERE i.createdAt >= :from AND i.createdAt < :to
            """)
  long countCreatedBetween(@Param("from") Instant from, @Param("to") Instant to);

  @Query(
      """
            SELECT COUNT(i) FROM SubscriptionPaymentIntent i
            WHERE i.status = :status
              AND i.paidAt IS NOT NULL
              AND i.paidAt >= :from
              AND i.paidAt < :to
            """)
  long countPaidBetween(
      @Param("status") String status, @Param("from") Instant from, @Param("to") Instant to);

  @Query(
      value =
          """
            SELECT DATE(paid_at) AS d, COALESCE(SUM(amount), 0)
            FROM subscription_payment_intent
            WHERE status = 'paid' AND paid_at >= :from AND paid_at < :to
            GROUP BY DATE(paid_at)
            ORDER BY d
            """,
      nativeQuery = true)
  List<Object[]> sumPaidByDay(@Param("from") Instant from, @Param("to") Instant to);

  @Query(
      value =
          """
            SELECT DATE(created_at) AS d, COALESCE(SUM(amount), 0)
            FROM subscription_payment_intent
            WHERE status = :status AND created_at >= :from AND created_at < :to
            GROUP BY DATE(created_at)
            ORDER BY d
            """,
      nativeQuery = true)
  List<Object[]> sumByStatusCreatedByDay(
      @Param("status") String status, @Param("from") Instant from, @Param("to") Instant to);

  List<SubscriptionPaymentIntent> findByExternalRefContainingIgnoreCase(
      String externalRef, Pageable pageable);
}
