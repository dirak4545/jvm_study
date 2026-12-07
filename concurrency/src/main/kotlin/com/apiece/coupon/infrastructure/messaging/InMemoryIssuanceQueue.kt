package com.apiece.coupon.infrastructure.messaging

import com.apiece.coupon.support.QueueFullException
import org.springframework.stereotype.Component
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** 크기 제한이 있는 발급 요청 큐. 가득 차면 [QueueFullException]으로 503을 돌려줍니다. */
@Component
class InMemoryIssuanceQueue {
    private val queue = LinkedBlockingQueue<IssuanceRequested>(CAPACITY)

    /** 큐에 삽입 */
    fun enqueue(event: IssuanceRequested) {
        if (!queue.offer(event)) throw QueueFullException()
    }

    /** 큐에서 꺼내기, 폴링 */
    fun poll(): IssuanceRequested? = queue.poll(POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS)

    /** 큐의 크기*/
    fun size(): Int = queue.size

    companion object {
        private const val CAPACITY = 10_000
        private const val POLL_TIMEOUT_MS = 100L
    }
}
