package com.apiece.coupon.application

import com.apiece.coupon.api.dto.CreateCouponRequest
import com.apiece.coupon.domain.Coupon
import com.apiece.coupon.domain.CouponRepository
import com.apiece.coupon.infrastructure.messaging.IssuanceRequested
import com.apiece.coupon.support.AlreadyIssuedException
import com.apiece.coupon.support.CouponNotFoundException
import com.apiece.coupon.support.NotStartedException
import com.apiece.coupon.support.QueueFullException
import com.apiece.coupon.support.SoldOutException
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test
import org.springframework.context.ApplicationEventPublisher
import org.springframework.core.task.TaskRejectedException
import java.time.LocalDateTime
import java.util.Optional
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CouponServiceTest {

    private val couponRepository = mockk<CouponRepository>()
    private val couponIssuer = mockk<CouponIssuer>(relaxUnitFun = true)
    private val eventPublisher = mockk<ApplicationEventPublisher>(relaxUnitFun = true)
    private val service = CouponService(couponRepository, couponIssuer, eventPublisher)

    @Test
    fun `행사 생성하면 저장된 ID로 Redis 재고 초기화`() {
        val saved = coupon(id = 1L, totalQuantity = 100)
        every { couponRepository.save(any()) } returns saved

        val result = service.createCoupon(CreateCouponRequest("5월 행사", 100, 7))

        assertEquals(1L, result.id)
        assertEquals(100, result.totalQuantity)
        verify(exactly = 1) { couponIssuer.initStock(1L, 100) }
    }

    @Test
    fun `Redis 재고 확보 후 발급 이벤트를 발행하고 id 없는 Issuance 반환`() {
        val coupon = coupon(id = 1L, totalQuantity = 10, issuedQuantity = 5)
        val captured = slot<IssuanceRequested>()
        every { couponRepository.findById(1L) } returns Optional.of(coupon)
        every { eventPublisher.publishEvent(capture<IssuanceRequested>(captured)) } returns Unit

        val result = service.issue(1L, 42L)

        verifyOrder {
            couponIssuer.tryIssue(1L, 42L, 5)
            eventPublisher.publishEvent(any<IssuanceRequested>())
        }
        assertEquals(1L, captured.captured.couponId)
        assertEquals(42L, captured.captured.userId)
        assertEquals(42L, result.userId)
        assertEquals(1L, result.couponId)
        assertEquals(captured.captured.expiresAt, result.expiresAt)
        assertNull(result.id) // 비동기 저장이라 아직 DB id 없음
    }

    @Test
    fun `행사 없으면 CouponNotFoundException`() {
        every { couponRepository.findById(99L) } returns Optional.empty()
        assertFailsWith<CouponNotFoundException> { service.issue(99L, 42L) }
    }

    @Test
    fun `시작 시각 전이면 NotStartedException`() {
        val future = LocalDateTime.now().plusDays(1)
        every { couponRepository.findById(1L) } returns Optional.of(coupon(id = 1L, startsAt = future))
        assertFailsWith<NotStartedException> { service.issue(1L, 42L) }
    }

    @Test
    fun `Redis에서 매진이면 이벤트를 발행하지 않음`() {
        every { couponRepository.findById(1L) } returns Optional.of(coupon(id = 1L, totalQuantity = 5, issuedQuantity = 5))
        every { couponIssuer.tryIssue(1L, 42L, 0) } throws SoldOutException()

        assertFailsWith<SoldOutException> { service.issue(1L, 42L) }
        verify(exactly = 0) { eventPublisher.publishEvent(any<IssuanceRequested>()) }
    }

    @Test
    fun `Redis에서 이미 발급된 사용자면 AlreadyIssuedException 전파 (이벤트 발행 없음)`() {
        every { couponRepository.findById(1L) } returns Optional.of(coupon(id = 1L))
        every { couponIssuer.tryIssue(1L, 42L, any()) } throws AlreadyIssuedException()

        assertFailsWith<AlreadyIssuedException> { service.issue(1L, 42L) }
        verify(exactly = 0) { eventPublisher.publishEvent(any<IssuanceRequested>()) }
    }

    @Test
    fun `실행기 큐가 가득 차 작업이 거절되면 QueueFullException(503)으로 변환`() {
        every { couponRepository.findById(1L) } returns Optional.of(coupon(id = 1L))
        every { eventPublisher.publishEvent(any<IssuanceRequested>()) } throws TaskRejectedException("full")

        assertFailsWith<QueueFullException> { service.issue(1L, 42L) }
    }

    private fun coupon(
        id: Long? = null,
        totalQuantity: Int = 100,
        issuedQuantity: Int = 0,
        startsAt: LocalDateTime? = null,
        validityDays: Int = 7,
    ) = Coupon(
        name = "테스트",
        totalQuantity = totalQuantity,
        validityDays = validityDays,
        startsAt = startsAt,
        issuedQuantity = issuedQuantity,
        id = id,
    )
}
