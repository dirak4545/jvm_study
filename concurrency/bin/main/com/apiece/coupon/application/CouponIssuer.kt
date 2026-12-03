package com.apiece.coupon.application

import com.apiece.coupon.support.SoldOutException
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component

@Component
class CouponIssuer (
    private val redisTemplate: StringRedisTemplate
) {
    private val script: RedisScript<Long> = RedisScript.of(
        ClassPathResource("lua/issue.lua"),
        Long::class.java
    )

    fun tryIssue(couponId: Long) {
        val raw = redisTemplate.execute(
            script,
            listOf(stockKey(couponId)),
        ) ?: error("Lua 스크립트 결과가 null 입니다.")

        when (raw) {
            1L -> Unit
            0L -> throw SoldOutException("쿠폰이 모두 소진되었습니다.")
            else -> error("Lua 스크립트 결과가 잘못되었습니다. raw: $raw")
        }
    }

    fun initStock(couponId: Long, totalQuantity: Int) {
        redisTemplate.opsForValue().set(stockKey(couponId), totalQuantity.toString())
    }

    private fun stockKey(couponId: Long) = "coupon:$couponId:stock"
}
