package com.apiece.coupon.infrastructure.messaging

import org.apache.kafka.clients.admin.AdminClientConfig
import org.apache.kafka.clients.admin.NewTopic
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.TopicBuilder
import org.springframework.kafka.core.KafkaAdmin

/**
 * 앱이 뜰 때 발급 토픽과 DLT를 만듭니다. 이미 있으면 그대로 둡니다.
 *
 * DLT는 원본과 같은 파티션 번호로 보내므로 파티션 수를 원본과 맞춥니다.
 * 브로커가 1대라 복제본 수는 1을 넘을 수 없습니다.
 */
@Configuration
class KafkaTopicConfig(
    @Value("\${spring.kafka.bootstrap-servers}") private val bootstrapServers: String,
) {

    /**
     * [NewTopic] 빈을 읽어 실제 토픽을 만드는 관리 클라이언트입니다.
     * Spring Boot 4는 `spring-kafka`만으로는 Kafka 자동 설정이 들어오지 않아 직접 등록합니다.
     */
    @Bean
    fun kafkaAdmin(): KafkaAdmin =
        KafkaAdmin(mapOf<String, Any>(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG to bootstrapServers))

    @Bean
    fun issuanceRequestedTopic(): NewTopic =
        TopicBuilder.name(IssuanceTopics.REQUESTED).partitions(3).replicas(1).build()

    @Bean
    fun issuanceRequestedDltTopic(): NewTopic =
        TopicBuilder.name(IssuanceTopics.REQUESTED_DLT).partitions(3).replicas(1).build()
}
