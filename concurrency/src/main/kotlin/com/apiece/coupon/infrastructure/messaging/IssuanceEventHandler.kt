package com.apiece.coupon.infrastructure.messaging

import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Component

/** [IssuanceRequested] 이벤트를 받아 전용 스레드 풀에서 DB에 씁니다. */
@Component
class IssuanceEventHandler(
    private val issuanceWriter: IssuanceWriter,
) {
    @Async(ISSUANCE_TASK_EXECUTOR)
    @EventListener
    fun handle(event: IssuanceRequested) {
        issuanceWriter.write(event)
    }
}
