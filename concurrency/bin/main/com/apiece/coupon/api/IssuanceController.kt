package com.apiece.coupon.api

import com.apiece.coupon.api.dto.IssuanceResponse
import com.apiece.coupon.application.IssuanceService
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 발급된 쿠폰의 사용 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/issuances")
class IssuanceController(
    private val issuanceService: IssuanceService,
) {

    /** [issuanceId]로 발급 건을 지정하고, `X-User-Id` 헤더의 [userId]로 사용을 요청합니다. */
    @PostMapping("/{issuanceId}/use")
    fun use(
        @PathVariable issuanceId: Long,
        @RequestHeader("X-User-Id") userId: Long,
    ): IssuanceResponse {
        val issuance = issuanceService.use(issuanceId, userId)
        return IssuanceResponse.from(issuance)
    }
}
