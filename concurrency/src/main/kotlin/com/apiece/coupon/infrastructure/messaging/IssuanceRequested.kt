package com.apiece.coupon.infrastructure.messaging

import java.time.LocalDateTime

/** 큐에 넣을 발급 요청 */
class IssuanceRequested(
    val couponId: Long,
    val userId: Long,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime,
)
