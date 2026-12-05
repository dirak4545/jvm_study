package com.apiece.coupon.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

/**
 * 쿠폰 행사의 발급 수량, 시작 시각, 유효 일수를 관리하는 JPA 엔티티입니다.
 *
 * @property totalQuantity 이 행사의 총 발급 한도입니다.
 * @property issuedQuantity 현재까지 발급된 수량입니다.
 * @property validityDays 개별 발급 건의 만료 시각을 계산할 때 사용하는 일수입니다.
 * @property startsAt 발급을 시작할 시각입니다. 값이 없으면 언제든 발급을 시작할 수 있습니다.
 */
@Entity
@Table(name = "coupon")
class Coupon(
    @Column(nullable = false, length = 80) // 쿠폰 이름
    var name: String,

    @Column(name = "total_quantity", nullable = false)
    var totalQuantity: Int,

    @Column(name = "issued_quantity", nullable = false)
    var issuedQuantity: Int = 0,

    @Column(name = "validity_days", nullable = false)
    var validityDays: Int = 7,

    @Column(name = "starts_at")
    var startsAt: LocalDateTime? = null,

    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** [now]가 발급 시작 시각에 도달했거나 시작 시각이 설정되지 않았으면 `true`를 반환합니다. */
    fun isBookingOpen(now: LocalDateTime): Boolean =
        startsAt?.let { !now.isBefore(it) } ?: true

    // /** 발급 수량이 총 발급 한도에 도달했는지 확인합니다. */
    // fun isSoldOut(): Boolean = issuedQuantity >= totalQuantity
    //redis lua 스크립트로 발급 수량을 관리하므로, isSoldOut() 메서드는 더 이상 필요하지 않습니다.
}
