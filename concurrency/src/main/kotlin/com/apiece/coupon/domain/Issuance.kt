package com.apiece.coupon.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime

/**
 * 한 사용자가 한 행사에서 발급받은 쿠폰의 상태와 시각을 기록하는 JPA 엔티티입니다.
 *
 * 데이터베이스의 유니크 제약으로 같은 사용자와 쿠폰 행사 조합을 한 건만 저장합니다.
 *
 * @property status 저장된 발급 상태입니다. 신규 발급 건의 상태는 [IssuanceStatus.ISSUED]입니다.
 * @property expiresAt 쿠폰을 더 이상 사용할 수 없는 첫 시각입니다.
 * @property usedAt 사용을 완료한 시각입니다. 사용 전에는 값이 없습니다.
 */
@Entity
@Table(
    name = "issuance",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_issuance_user_coupon",
            columnNames = ["user_id", "coupon_id"],
        ),
    ],
    indexes = [
        Index(name = "idx_issuance_status", columnList = "status"),
        Index(name = "idx_issuance_coupon", columnList = "coupon_id"),
    ],
)
class Issuance(
    @Column(name = "user_id", nullable = false)
    var userId: Long,

    @Column(name = "coupon_id", nullable = false)
    var couponId: Long,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    var status: IssuanceStatus = IssuanceStatus.ISSUED,

    @Column(name = "issued_at", nullable = false, updatable = false)
    var issuedAt: LocalDateTime,

    @Column(name = "expires_at", nullable = false)
    var expiresAt: LocalDateTime,

    @Column(name = "used_at")
    var usedAt: LocalDateTime? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** [now]가 [expiresAt]과 같거나 이후인지 확인합니다. */
    fun isExpired(now: LocalDateTime): Boolean = !now.isBefore(expiresAt)

    /** 발급 상태를 [IssuanceStatus.USED]로 바꾸고 [now]를 사용 시각으로 기록합니다. */
    fun markUsed(now: LocalDateTime) {
        status = IssuanceStatus.USED
        usedAt = now
    }

    /** 저장할 발급 상태를 [IssuanceStatus.EXPIRED]로 전환합니다. */
    fun markExpired() {
        status = IssuanceStatus.EXPIRED
    }
}
