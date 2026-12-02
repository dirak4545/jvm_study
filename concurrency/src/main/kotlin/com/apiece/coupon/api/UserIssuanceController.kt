package com.apiece.coupon.api

import com.apiece.coupon.api.dto.IssuanceResponse
import com.apiece.coupon.application.IssuanceService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 요청 사용자에게 발급된 쿠폰 목록을 조회하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/users/me/issuances")
class UserIssuanceController(
    private val issuanceService: IssuanceService,
) {

    /** `X-User-Id` 헤더의 [userId]에 해당하는 발급 내역을 최신 발급순으로 반환합니다. */
    @GetMapping
    fun listMine(@RequestHeader("X-User-Id") userId: Long): List<IssuanceResponse> =
        issuanceService.findByUser(userId).map(IssuanceResponse::from)
}
