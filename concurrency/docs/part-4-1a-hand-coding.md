# Part 4-1a 손코딩

`jvm_study/concurrency/` 기준 경로입니다. 아래 코드는 원본 GitHub 브랜치의 구현을 이 프로젝트에 옮겨 볼 수 있도록 순서대로 정리했습니다.

- [Part 4-0 로드테스트 기준선](https://github.com/apieceofcoding/coupon/compare/part-3-2c-kafka...part-4-0-load-test)
- [Part 4-1a 단순 Redis 캐시](https://github.com/apieceofcoding/coupon/compare/part-4-0-load-test...part-4-1a-cache-naive)

## 구현 순서

1. 설정 등록과 메트릭 API를 연결합니다. 로드테스트 러너가 `GET /metrics/cache`와 `POST /metrics/cache/reset`을 사용합니다.
2. `CouponIssuePolicy`에는 발급 시작 시각과 유효 기간만 담습니다. `coupon:{id}:issue-policy` 키를 조회하고, 미스 때만 DB에서 읽어 JSON과 TTL을 저장합니다.
3. `CouponIssuer.kt`와 `issue.lua`를 함께 바꿉니다. 기존 Lua는 재고 초기값과 사용자 ID를 받지만 원본 Part 4-1a는 사용자 ID만 받습니다. 이 구현에서는 새 쿠폰을 만들 때 재고 키가 초기화되며, 기존 쿠폰의 재고 키가 사라졌으면 발급 시 매진으로 처리됩니다. 기존 DB 데이터를 유지하는 환경에서 그 동작을 적용하기 전에 재고 키 상태를 확인하세요.
4. `CouponService`에서 정책 리더를 사용하고 기존 Kafka 발행 흐름을 연결합니다. 테스트의 생성자와 mock도 함께 수정합니다. 쿠폰 생성 응답의 `CouponResponse`는 이 캐시 구현에 필요하지 않아 현재 프로젝트의 응답 필드를 유지할 수 있습니다.

## 1. CacheProperties.kt

`src/main/kotlin/com/apiece/coupon/infrastructure/cache/CacheProperties.kt`

```kotlin
package com.apiece.coupon.infrastructure.cache

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "coupon.cache")
class CacheProperties(
    val ttlMs: Long,
    val simulatedLoadLatencyMs: Long,
)
```

## 2. CouponApplication.kt

`src/main/kotlin/com/apiece/coupon/CouponApplication.kt`

```kotlin
package com.apiece.coupon

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class CouponApplication

fun main(args: Array<String>) {
	runApplication<CouponApplication>(*args)
}
```

## 3. CacheMetrics.kt

`src/main/kotlin/com/apiece/coupon/application/CacheMetrics.kt`

```kotlin
package com.apiece.coupon.application

import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicLong

@Component
class CacheMetrics {
    private val couponDbReads = AtomicLong()
    private val couponCacheHits = AtomicLong()
    private val soldOutRedisExists = AtomicLong()
    private val soldOutFastPathHits = AtomicLong()

    fun incrementCouponDbRead() {
        couponDbReads.incrementAndGet()
    }

    fun incrementCouponCacheHit() {
        couponCacheHits.incrementAndGet()
    }

    fun incrementSoldOutRedisExists() {
        soldOutRedisExists.incrementAndGet()
    }

    fun incrementSoldOutFastPathHit() {
        soldOutFastPathHits.incrementAndGet()
    }

    fun snapshot(): CacheMetricsSnapshot = CacheMetricsSnapshot(
        couponDbReads = couponDbReads.get(),
        couponCacheHits = couponCacheHits.get(),
        soldOutRedisExists = soldOutRedisExists.get(),
        soldOutFastPathHits = soldOutFastPathHits.get(),
    )

    fun reset() {
        couponDbReads.set(0)
        couponCacheHits.set(0)
        soldOutRedisExists.set(0)
        soldOutFastPathHits.set(0)
    }
}

class CacheMetricsSnapshot(
    val couponDbReads: Long,
    val couponCacheHits: Long,
    val soldOutRedisExists: Long,
    val soldOutFastPathHits: Long,
)
```

## 4. CacheMetricsResponse.kt

`src/main/kotlin/com/apiece/coupon/api/dto/CacheMetricsResponse.kt`

```kotlin
package com.apiece.coupon.api.dto

import com.apiece.coupon.application.CacheMetricsSnapshot

class CacheMetricsResponse(
    val couponDbReads: Long,
    val couponCacheHits: Long,
    val soldOutRedisExists: Long,
    val soldOutFastPathHits: Long,
) {
    companion object {
        fun from(snapshot: CacheMetricsSnapshot): CacheMetricsResponse = CacheMetricsResponse(
            couponDbReads = snapshot.couponDbReads,
            couponCacheHits = snapshot.couponCacheHits,
            soldOutRedisExists = snapshot.soldOutRedisExists,
            soldOutFastPathHits = snapshot.soldOutFastPathHits,
        )
    }
}
```

## 5. CacheMetricsController.kt

`src/main/kotlin/com/apiece/coupon/api/CacheMetricsController.kt`

```kotlin
package com.apiece.coupon.api

import com.apiece.coupon.api.dto.CacheMetricsResponse
import com.apiece.coupon.application.CacheMetrics
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/metrics/cache")
class CacheMetricsController(
    private val cacheMetrics: CacheMetrics,
) {

    @GetMapping
    fun snapshot(): CacheMetricsResponse =
        CacheMetricsResponse.from(cacheMetrics.snapshot())

    @PostMapping("/reset")
    fun reset() {
        cacheMetrics.reset()
    }
}
```

## 6. CouponIssuePolicy.kt

`src/main/kotlin/com/apiece/coupon/application/CouponIssuePolicy.kt`

```kotlin
package com.apiece.coupon.application

import com.apiece.coupon.domain.Coupon
import java.time.LocalDateTime

class CouponIssuePolicy(
    val startsAt: LocalDateTime?,
    val validityDays: Int,
) {
    fun isBookingOpen(now: LocalDateTime): Boolean = startsAt == null || !now.isBefore(startsAt)

    companion object {
        fun from(coupon: Coupon): CouponIssuePolicy = CouponIssuePolicy(
            startsAt = coupon.startsAt,
            validityDays = coupon.validityDays,
        )
    }
}
```

## 7. CouponCacheRepository.kt

`src/main/kotlin/com/apiece/coupon/infrastructure/cache/CouponCacheRepository.kt`

```kotlin
package com.apiece.coupon.infrastructure.cache

import com.apiece.coupon.application.CacheMetrics
import com.apiece.coupon.application.CouponIssuePolicy
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper
import java.time.Duration

@Repository
class CouponCacheRepository(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
    private val cacheProperties: CacheProperties,
    private val cacheMetrics: CacheMetrics,
) {

    fun getIssuePolicyOrLoad(id: Long, loader: () -> CouponIssuePolicy): CouponIssuePolicy =
        getOrLoad(
            key = "coupon:$id:issue-policy",
            loader = loader,
        )

    private fun getOrLoad(
        key: String,
        loader: () -> CouponIssuePolicy,
    ): CouponIssuePolicy {
        redisTemplate.opsForValue().get(key)?.let { cached ->
            cacheMetrics.incrementCouponCacheHit()
            return objectMapper.readValue(cached, CouponIssuePolicy::class.java)
        }
        cacheMetrics.incrementCouponDbRead()
        val response = loader()
        redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(response), Duration.ofMillis(cacheProperties.ttlMs))
        return response
    }
}
```

## 8. CouponIssuePolicyReader.kt

`src/main/kotlin/com/apiece/coupon/application/CouponIssuePolicyReader.kt`

```kotlin
package com.apiece.coupon.application

import com.apiece.coupon.domain.CouponRepository
import com.apiece.coupon.infrastructure.cache.CacheProperties
import com.apiece.coupon.infrastructure.cache.CouponCacheRepository
import com.apiece.coupon.support.CouponNotFoundException
import org.springframework.stereotype.Service

@Service
class CouponIssuePolicyReader(
    private val couponRepository: CouponRepository,
    private val couponCacheRepository: CouponCacheRepository,
    private val cacheProperties: CacheProperties,
) {

    fun get(id: Long): CouponIssuePolicy = couponCacheRepository.getIssuePolicyOrLoad(id) {
        Thread.sleep(cacheProperties.simulatedLoadLatencyMs)
        couponRepository.findById(id)
            .orElseThrow { CouponNotFoundException() }
            .let(CouponIssuePolicy::from)
    }
}
```

## 9. CouponIssuer.kt

`src/main/kotlin/com/apiece/coupon/application/CouponIssuer.kt`

```kotlin
package com.apiece.coupon.application

import com.apiece.coupon.support.AlreadyIssuedException
import com.apiece.coupon.support.SoldOutException
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component

@Component
class CouponIssuer(
    private val redisTemplate: StringRedisTemplate,
) {

    private val script: RedisScript<Long> = RedisScript.of(
        ClassPathResource("lua/issue.lua"),
        Long::class.java,
    )

    fun tryIssue(couponId: Long, userId: Long) {
        val raw = redisTemplate.execute(
            script,
            listOf(stockKey(couponId), usersKey(couponId)),
            userId.toString(),
        ) ?: error("Lua 스크립트 결과가 null")

        when (raw) {
            1L -> Unit
            0L -> throw SoldOutException()
            -1L -> throw AlreadyIssuedException()
            else -> error("예상치 못한 Lua 결과: $raw")
        }
    }

    fun initStock(couponId: Long, totalQuantity: Int) {
        redisTemplate.opsForValue().set(stockKey(couponId), totalQuantity.toString())
    }

    private fun stockKey(couponId: Long) = "coupon:$couponId:stock"
    private fun usersKey(couponId: Long) = "coupon:$couponId:users"
}
```

## 10. issue.lua

`src/main/resources/lua/issue.lua`

```lua
-- 발급 원자 처리. Redis 단일 스레드 + 스크립트 단위 atomic 으로
-- 재고 차감 + 사용자 추가 를 한 덩어리에 묶는다.
--
-- KEYS[1] = coupon:{id}:stock   (재고 카운터, 행사 생성 시 totalQuantity 로 초기화)
-- KEYS[2] = coupon:{id}:users   (발급된 사용자 set)
-- ARGV[1] = user_id
-- 반환:
--   1   발급 성공
--   0   매진
--  -1   이미 발급된 사용자

if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
  return -1
end

local remaining = tonumber(redis.call('GET', KEYS[1]) or '0')
if remaining <= 0 then
  return 0
end

redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
return 1
```

## 11. CouponService.kt

`src/main/kotlin/com/apiece/coupon/application/CouponService.kt`

```kotlin
package com.apiece.coupon.application

import com.apiece.coupon.api.dto.CreateCouponRequest
import com.apiece.coupon.domain.Coupon
import com.apiece.coupon.domain.CouponRepository
import com.apiece.coupon.domain.Issuance
import com.apiece.coupon.infrastructure.messaging.IssuanceRequestProducer
import com.apiece.coupon.infrastructure.messaging.IssuanceRequested
import com.apiece.coupon.support.NotStartedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
class CouponService(
    private val couponRepository: CouponRepository,
    private val couponIssuePolicyReader: CouponIssuePolicyReader,
    private val couponIssuer: CouponIssuer,
    private val issuanceRequestProducer: IssuanceRequestProducer,
) {

    @Transactional
    fun createCoupon(request: CreateCouponRequest): Coupon {
        val coupon = couponRepository.save(
            Coupon(
                name = request.name,
                totalQuantity = request.totalQuantity,
                validityDays = request.validityDays,
                startsAt = request.startsAt,
            )
        )
        couponIssuer.initStock(coupon.id!!, coupon.totalQuantity)
        return coupon
    }

    fun issue(couponId: Long, userId: Long): Issuance {
        val policy = couponIssuePolicyReader.get(couponId)

        val now = LocalDateTime.now()
        if (!policy.isBookingOpen(now)) {
            throw NotStartedException()
        }

        couponIssuer.tryIssue(couponId, userId)

        val expiresAt = now.plusDays(policy.validityDays.toLong())
        issuanceRequestProducer.publish(
            IssuanceRequested(
                couponId = couponId,
                userId = userId,
                issuedAt = now,
                expiresAt = expiresAt,
            )
        )

        return Issuance(
            userId = userId,
            couponId = couponId,
            issuedAt = now,
            expiresAt = expiresAt,
        )
    }
}
```

## 12. CouponServiceTest.kt

`src/test/kotlin/com/apiece/coupon/application/CouponServiceTest.kt`

```kotlin
package com.apiece.coupon.application

import com.apiece.coupon.api.dto.CreateCouponRequest
import com.apiece.coupon.domain.Coupon
import com.apiece.coupon.domain.CouponRepository
import com.apiece.coupon.infrastructure.messaging.IssuanceRequestProducer
import com.apiece.coupon.infrastructure.messaging.IssuanceRequested
import com.apiece.coupon.support.AlreadyIssuedException
import com.apiece.coupon.support.CouponNotFoundException
import com.apiece.coupon.support.NotStartedException
import com.apiece.coupon.support.SoldOutException
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CouponServiceTest {

    private val couponRepository = mockk<CouponRepository>(relaxUnitFun = true)
    private val couponIssuePolicyReader = mockk<CouponIssuePolicyReader>()
    private val couponIssuer = mockk<CouponIssuer>(relaxUnitFun = true)
    private val producer = mockk<IssuanceRequestProducer>(relaxUnitFun = true)
    private val service = CouponService(couponRepository, couponIssuePolicyReader, couponIssuer, producer)

    @Test
    fun `행사 생성하면 Redis 재고 키 초기화`() {
        val saved = coupon(id = 7L, totalQuantity = 5000)
        every { couponRepository.save(any()) } returns saved

        val result = service.createCoupon(CreateCouponRequest("Flash Event", 5000, 7))

        assertEquals(7L, result.id)
        verify { couponIssuer.initStock(7L, 5000) }
    }

    @Test
    fun `발급 성공시 Kafka 로 IssuanceRequested publish + id 없는 Issuance 반환`() {
        val captured = slot<IssuanceRequested>()
        every { couponIssuePolicyReader.get(1L) } returns CouponIssuePolicy(startsAt = null, validityDays = 7)
        every { producer.publish(capture(captured)) } returns Unit

        val result = service.issue(1L, 42L)

        verify { couponIssuer.tryIssue(1L, 42L) }
        verify { producer.publish(any()) }
        assertEquals(42L, captured.captured.userId)
        assertEquals(1L, captured.captured.couponId)
        assertEquals(42L, result.userId)
        assertEquals(1L, result.couponId)
        assertNull(result.id) // 비동기 흐름이라 DB id 없음
    }

    @Test
    fun `행사 없으면 CouponNotFoundException`() {
        every { couponIssuePolicyReader.get(99L) } throws CouponNotFoundException()
        assertFailsWith<CouponNotFoundException> { service.issue(99L, 42L) }
    }

    @Test
    fun `시작 시각 전이면 NotStartedException`() {
        val future = LocalDateTime.now().plusDays(1)
        every { couponIssuePolicyReader.get(1L) } returns CouponIssuePolicy(startsAt = future, validityDays = 7)
        assertFailsWith<NotStartedException> { service.issue(1L, 42L) }
    }

    @Test
    fun `Issuer 가 SoldOutException 을 던지면 그대로 전파 (publish 없음)`() {
        every { couponIssuePolicyReader.get(1L) } returns CouponIssuePolicy(startsAt = null, validityDays = 7)
        every { couponIssuer.tryIssue(1L, 42L) } throws SoldOutException()

        assertFailsWith<SoldOutException> { service.issue(1L, 42L) }
        verify(exactly = 0) { producer.publish(any()) }
    }

    @Test
    fun `Issuer 가 AlreadyIssuedException 을 던지면 그대로 전파`() {
        every { couponIssuePolicyReader.get(1L) } returns CouponIssuePolicy(startsAt = null, validityDays = 7)
        every { couponIssuer.tryIssue(1L, 42L) } throws AlreadyIssuedException()
        assertFailsWith<AlreadyIssuedException> { service.issue(1L, 42L) }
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
```

## 실행

저장소 루트에서 PowerShell로 빌드하고 실습 서비스를 올립니다.

```powershell
.\gradlew.bat :concurrency:test :concurrency:jibDockerBuild
docker compose -f concurrency/docker-compose.yml up -d
```

Git Bash에서 `curl`, `jq`, `k6`가 PATH에 있는 상태로 실행합니다. 러너는 회차마다 실습 DB의 `coupon`과 `issuance` 테이블 및 Redis DB를 초기화합니다.

```bash
cd concurrency
bash scripts/load/part-4/run.sh --once policy
```

`policy`는 시작 전 쿠폰에 초당 500건을 30초간 보내므로 발급이 거절되는 게 정상입니다. `couponDbReads`와 `couponCacheHits`로 조회 경로를 비교하세요. Docker Compose 기본값은 TTL 1초, DB 조회 지연 시뮬레이션 100ms입니다. TTL 직후 동시 미스 때는 여러 요청이 DB를 조회할 수 있습니다. 그 부분이 Part 4-1b에서 Single-flight로 바뀝니다. 매진 시나리오는 `policy`를 `sellout`으로 바꿔 실행합니다.
