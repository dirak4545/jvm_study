package com.apiece.coupon.infrastructure.messaging

import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component

/** 발급 요청을 userId를 key로 Kafka에 보냅니다. 같은 사용자의 메시지는 같은 파티션으로 갑니다. */
@Component
class IssuanceRequestProducer(
    private val kafkaTemplate: KafkaTemplate<String, Any>,
) {
    fun publish(event: IssuanceRequested) {
        kafkaTemplate.send(IssuanceTopics.REQUESTED, event.userId.toString(), event)
    }
}
