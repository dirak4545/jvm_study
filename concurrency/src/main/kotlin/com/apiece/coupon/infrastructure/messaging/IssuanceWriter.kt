package com.apiece.coupon.infrastructure.messaging

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

/** 트랜잭션 밖에서 UNIQUE 제약 위반(중복 저장)을 무시합니다. */
@Component
class IssuanceWriter(
    private val issuanceTransactionalWriter: IssuanceTransactionalWriter,
) {
    fun write(event: IssuanceRequested) {
        try {
            issuanceTransactionalWriter.insertAndIncrement(event)
        } catch (e: DataIntegrityViolationException) {
            log.debug { "UNIQUE 위반은 멱등 처리: couponId=${event.couponId}, userId=${event.userId}" }
        }
    }
}
