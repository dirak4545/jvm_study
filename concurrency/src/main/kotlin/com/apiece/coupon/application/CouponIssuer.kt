package com.apiece.coupon.application

import com.apiece.coupon.support.SoldOutException
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component

@Component
class CouponIssuer {
    private val redisTemplate: StringRedisTemplate,
} {
    private val script: RedisScript<Long> = RedisScript
}