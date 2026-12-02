package com.apiece.coupon.domain

import org.springframework.data.jpa.repository.JpaRepository

/** [Coupon] 행사를 행사 ID로 조회하고 저장하는 Spring Data JPA 저장소입니다. */
interface CouponRepository : JpaRepository<Coupon, Long>
