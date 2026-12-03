package com.apiece.coupon.api.dto

import java.time.LocalDateTime

/**
 * 쿠폰 행사를 생성할 때 받는 JSON 요청 본문입니다.
 *
 * @property name 쿠폰 행사 이름입니다.
 * @property totalQuantity 발급 가능한 총수량이며, 기본값은 5,000개입니다.
 * @property validityDays 각 쿠폰의 발급 시각부터 적용되는 유효 일수이며, 기본값은 7일입니다.
 * @property startsAt 발급 시작 시각입니다. 생략하면 저장 직후부터 발급할 수 있습니다.
 */
class CreateCouponRequest(
    val name: String,
    val totalQuantity: Int = 5000,
    val validityDays: Int = 7,
    val startsAt: LocalDateTime? = null,
)
