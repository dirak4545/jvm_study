package com.apiece.coupon.api.dto

import com.apiece.coupon.domain.Issuance
import com.apiece.coupon.domain.IssuanceStatus
import java.time.LocalDateTime

/**
 * 쿠폰 발급, 사용, 발급 내역 조회 API에서 사용하는 개별 발급 건의 응답입니다.
 *
 * @property id 발급 건의 식별자입니다. 발급 직후에는 DB 저장 전이라 값이 없습니다.
 * @property couponId 발급 대상이 된 쿠폰 행사의 식별자입니다.
 * @property status 저장된 사용 상태입니다. 만료 시각은 [expiresAt]으로 제공됩니다.
 * @property usedAt 쿠폰을 사용한 시각입니다. 사용 전에는 값이 없습니다.
 */
class IssuanceResponse(
    val id: Long?,
    val userId: Long,
    val couponId: Long,
    val status: IssuanceStatus,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime,
    val usedAt: LocalDateTime?,
) {
    companion object {
        /** [issuance]의 소유자, 상태, 시각 정보를 응답으로 옮깁니다. */
        fun from(issuance: Issuance): IssuanceResponse = IssuanceResponse(
            id = issuance.id,
            userId = issuance.userId,
            couponId = issuance.couponId,
            status = issuance.status,
            issuedAt = issuance.issuedAt,
            expiresAt = issuance.expiresAt,
            usedAt = issuance.usedAt,
        )
    }
}
