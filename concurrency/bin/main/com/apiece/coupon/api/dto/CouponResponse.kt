package com.apiece.coupon.api.dto

import com.apiece.coupon.domain.Coupon
import java.time.LocalDateTime

/**
 * 쿠폰 행사 생성에 성공했을 때 반환하는 응답입니다.
 *
 * @property issuedQuantity 이 행사에서 지금까지 발급된 쿠폰 수입니다.
 * @property validityDays 개별 쿠폰의 발급 시각부터 적용되는 유효 일수입니다.
 * @property startsAt 발급을 시작할 시각입니다. 값이 없으면 즉시 발급할 수 있습니다.
 */
class CouponResponse(
    val id: Long,
    val name: String,
    val totalQuantity: Int,
    val issuedQuantity: Int,
    val validityDays: Int,
    val startsAt: LocalDateTime?,
    val createdAt: LocalDateTime,
) {
    companion object {
        /** 식별자가 할당된 [coupon]의 행사 정보와 수량을 응답으로 옮깁니다. */
        fun from(coupon: Coupon): CouponResponse = CouponResponse(
            id = requireNotNull(coupon.id),
            name = coupon.name,
            totalQuantity = coupon.totalQuantity,
            issuedQuantity = coupon.issuedQuantity,
            validityDays = coupon.validityDays,
            startsAt = coupon.startsAt,
            createdAt = coupon.createdAt,
        )
    }
}
