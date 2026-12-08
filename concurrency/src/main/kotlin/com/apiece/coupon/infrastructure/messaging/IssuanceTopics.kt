package com.apiece.coupon.infrastructure.messaging

/** 발급 요청 토픽, DLT, 컨슈머 그룹 이름 */
object IssuanceTopics {
    const val REQUESTED = "issuance.requested"
    const val REQUESTED_DLT = "issuance.requested.DLT"
    const val CONSUMER_GROUP = "issuance-worker"
}
