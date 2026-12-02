package com.apiece.coupon.application

import com.apiece.coupon.api.dto.CreateCouponRequest
import com.apiece.coupon.domain.Coupon
import com.apiece.coupon.domain.CouponRepository
import com.apiece.coupon.domain.Issuance
import com.apiece.coupon.domain.IssuanceRepository
import com.apiece.coupon.support.AlreadyIssuedException
import com.apiece.coupon.support.CouponNotFoundException
import com.apiece.coupon.support.NotStartedException
import com.apiece.coupon.support.SoldOutException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 쿠폰 행사를 등록하고, 발급 조건을 검사한 뒤 사용자별 발급 내역을 생성합니다. */
@Service
class CouponService(
    private val couponRepository: CouponRepository,
    private val issuanceRepository: IssuanceRepository,
) {

    /** 요청의 수량, 유효기간, 시작 시각으로 쿠폰 행사를 만들어 저장합니다. */
    @Transactional
    fun createCoupon(request: CreateCouponRequest): Coupon {
        val coupon = Coupon(
            name = request.name,
            totalQuantity = request.totalQuantity,
            validityDays = request.validityDays,
            startsAt = request.startsAt,
        )
        return couponRepository.save(coupon)
    }

    // v0: 동시성 방어 의도적 제외. v1(02-coupon-concurrency-design.md)에서 해결.
    /**
     * 시작 시각, 잔여 수량, 중복 발급 여부를 순서대로 확인한 뒤 쿠폰을 발급합니다.
     *
     * 발급 수량 변경은 JPA 변경 감지로 반영되며, 발급 내역과 같은 트랜잭션에서 커밋됩니다.
     * 이 버전은 조회한 수량을 기준으로 검사한 뒤 갱신하므로, 동시 요청이 같은 잔여 수량을 읽을 수 있습니다.
     *
     * @throws CouponNotFoundException [couponId]에 해당하는 행사가 없을 때 발생합니다.
     * @throws NotStartedException 발급 시작 시각 전에 요청하면 발생합니다.
     * @throws SoldOutException 발급 수량이 총수량에 도달했을 때 발생합니다.
     * @throws AlreadyIssuedException [userId]가 이 행사의 쿠폰을 이미 발급받았을 때 발생합니다.
     */
    @Transactional
    fun issue(couponId: Long, userId: Long): Issuance {
        val coupon = couponRepository.findById(couponId)
            .orElseThrow { CouponNotFoundException() }

        val now = LocalDateTime.now()

        if (!coupon.isBookingOpen(now)) {
            throw NotStartedException()
        }
        if (coupon.isSoldOut()) {
            throw SoldOutException()
        }
        if (issuanceRepository.existsByUserIdAndCouponId(userId, couponId)) {
            throw AlreadyIssuedException()
        }

        coupon.issuedQuantity++

        return issuanceRepository.save(
            Issuance(
                userId = userId,
                couponId = couponId,
                issuedAt = now,
                expiresAt = now.plusDays(coupon.validityDays.toLong()),
            )
        )
    }
}
