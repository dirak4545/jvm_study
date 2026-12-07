package com.apiece.coupon.infrastructure.messaging

import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

/** issuance.requested 토픽을 컨슈머 3개(파티션당 1개)로 읽어 DB에 씁니다. */
@Component
class IssuanceWorker(
    private val issuanceWriter: IssuanceWriter,
) {
    @KafkaListener(
        topics = [IssuanceTopics.REQUESTED],
        groupId = IssuanceTopics.CONSUMER_GROUP,
        concurrency = "3",
    )
    fun consume(event: IssuanceRequested) {
        issuanceWriter.write(event)
    }
}
