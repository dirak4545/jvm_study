package com.apiece.coupon.domain

import org.springframework.data.jpa.repository.JpaRepository

/** 발급 건의 저장과 사용자별 발급 이력 조회를 담당하는 Spring Data JPA 저장소입니다. */
interface IssuanceRepository : JpaRepository<Issuance, Long> {
    /** 상태와 관계없이 [userId]가 [couponId]의 쿠폰을 받은 기록이 있는지 확인합니다. */
    fun existsByUserIdAndCouponId(userId: Long, couponId: Long): Boolean

    /** [userId]의 발급 내역을 발급 시각 내림차순으로 조회합니다. */
    fun findByUserIdOrderByIssuedAtDesc(userId: Long): List<Issuance>
}
