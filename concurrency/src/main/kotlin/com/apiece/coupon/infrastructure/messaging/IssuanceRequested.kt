package com.apiece.coupon.infrastructure.messaging

import java.time.LocalDateTime

/** 큐에 넣을 발급 요청
 * 큐를 위한 DTO */
class IssuanceRequested(
    val couponId: Long,
    val userId: Long,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime,
)
