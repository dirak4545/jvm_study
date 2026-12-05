package com.apiece.coupon.domain

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

/** [Coupon] 행사를 행사 ID로 조회하고 저장하는 Spring Data JPA 저장소입니다. */
interface CouponRepository : JpaRepository<Coupon, Long> {

    /** DB가 현재 저장하고 있는 발급 수량을 한 번의 UPDATE로 증가시킵니다. */
    @Modifying
    @Query("UPDATE Coupon c SET c.issuedQuantity = c.issuedQuantity + 1 WHERE c.id = :id")
    fun incrementIssuedQuantity(@Param("id") id: Long): Int
}
