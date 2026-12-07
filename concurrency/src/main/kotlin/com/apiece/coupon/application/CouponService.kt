package com.apiece.coupon.application

import com.apiece.coupon.api.dto.CreateCouponRequest
import com.apiece.coupon.domain.Coupon
import com.apiece.coupon.domain.CouponRepository
import com.apiece.coupon.domain.Issuance
import com.apiece.coupon.infrastructure.messaging.IssuanceRequested
import com.apiece.coupon.support.AlreadyIssuedException
import com.apiece.coupon.support.CouponNotFoundException
import com.apiece.coupon.support.NotStartedException
import com.apiece.coupon.support.QueueFullException
import com.apiece.coupon.support.SoldOutException
import org.springframework.context.ApplicationEventPublisher
import org.springframework.core.task.TaskRejectedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 쿠폰 행사를 등록하고, 발급 조건을 검사한 뒤 사용자별 발급 내역을 생성합니다. */
@Service
class CouponService(
    private val couponRepository: CouponRepository,
    private val couponIssuer: CouponIssuer,
    private val eventPublisher: ApplicationEventPublisher,
) {

    /** 쿠폰 행사를 저장한 뒤 생성된 ID로 Redis 재고를 초기화합니다. */
    @Transactional
    fun createCoupon(request: CreateCouponRequest): Coupon {
        val coupon = couponRepository.save(
            Coupon(
                name = request.name,
                totalQuantity = request.totalQuantity,
                validityDays = request.validityDays,
                startsAt = request.startsAt,
            ),
        )
        couponIssuer.initStock(requireNotNull(coupon.id), coupon.totalQuantity)
        return coupon
    }

    /**
     * 시작 시각을 확인한 뒤 Redis Lua로 중복 발급 여부와 재고를 한 번에 확보합니다.
     *
     * DB 발급 수량 증가와 발급 이력 저장은 [IssuanceRequested] 이벤트를 발행해
     * `@Async` 리스너([com.apiece.coupon.infrastructure.messaging.IssuanceEventHandler])가 비동기로 처리합니다.
     * 그래서 반환하는 [Issuance]에는 아직 DB id가 없습니다.
     *
     * @throws CouponNotFoundException [couponId]에 해당하는 행사가 없을 때 발생합니다.
     * @throws NotStartedException 발급 시작 시각 전에 요청하면 발생합니다.
     * @throws SoldOutException 발급 수량이 총수량에 도달했을 때 발생합니다.
     * @throws AlreadyIssuedException [userId]가 이 행사의 쿠폰을 이미 발급받았을 때 발생합니다.
     * @throws QueueFullException 발급 실행기의 대기 큐가 가득 차 작업이 거절됐을 때 발생합니다.
     */
    fun issue(couponId: Long, userId: Long): Issuance {
        val coupon = couponRepository.findById(couponId)
            .orElseThrow { CouponNotFoundException() }

        val now = LocalDateTime.now()

        if (!coupon.isBookingOpen(now)) {
            throw NotStartedException()
        }

        val remainingInDatabase = (coupon.totalQuantity - coupon.issuedQuantity).coerceAtLeast(0)
        couponIssuer.tryIssue(couponId, userId, remainingInDatabase)

        /** 만료 시점 = 현재 시간 + 유효일자 */
        val expiresAt = now.plusDays(coupon.validityDays.toLong())
        try {
            eventPublisher.publishEvent(
                IssuanceRequested(
                    couponId = couponId,
                    userId = userId,
                    issuedAt = now,
                    expiresAt = expiresAt,
                )
            )
        } catch (e: TaskRejectedException) {
            // @Async 프록시가 요청 스레드에서 실행기에 작업을 넣다가 거절되면 여기로 온다. 500 대신 503으로 응답.
            throw QueueFullException()
        }

        return Issuance(
            userId = userId,
            couponId = couponId,
            issuedAt = now,
            expiresAt = expiresAt,
        )
    }
}
