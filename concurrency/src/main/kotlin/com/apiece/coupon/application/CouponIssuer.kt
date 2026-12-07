package com.apiece.coupon.application

import com.apiece.coupon.support.AlreadyIssuedException
import com.apiece.coupon.support.SoldOutException
import kotlin.jvm.javaObjectType
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component

/** Redis에서 쿠폰 재고를 초기화하고 한 장씩 확보합니다. */
@Component
class CouponIssuer(
    private val redisTemplate: StringRedisTemplate,
) {
    private val script: RedisScript<Long> = RedisScript.of(
        ClassPathResource("lua/issue.lua"),
        Long::class.javaObjectType,
    )

    /** 쿠폰 생성 시 총 발급 한도로 Redis 재고를 초기화합니다. */
    fun initStock(couponId: Long, totalQuantity: Int) {
        redisTemplate.opsForValue().set(stockKey(couponId), totalQuantity.toString())
    }

    /**
     * Redis에서 [userId]의 중복 발급 여부를 확인하고 재고를 한 장 확보합니다.
     *
     * 재고 키가 없는 기존 쿠폰은 [remainingInDatabase]로 초기화합니다.
     */
    fun tryIssue(couponId: Long, userId: Long, remainingInDatabase: Int) {
        val result = redisTemplate.execute(
            script,
            listOf(stockKey(couponId), usersKey(couponId)),
            remainingInDatabase.toString(),
            userId.toString(),
        ) ?: error("Lua 재고 차감 결과가 없습니다")

        when (result) {
            1L -> Unit
            0L -> throw SoldOutException()
            -1L -> throw AlreadyIssuedException()
            else -> error("예상하지 못한 Lua 재고 차감 결과: $result")
        }
    }

    private fun stockKey(couponId: Long) = "coupon:$couponId:stock"
    private fun usersKey(couponId: Long) = "coupon:$couponId:users"
}
