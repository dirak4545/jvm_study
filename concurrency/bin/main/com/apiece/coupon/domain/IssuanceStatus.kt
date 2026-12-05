package com.apiece.coupon.domain

/** 발급 건에 저장되는 쿠폰의 상태입니다. */
enum class IssuanceStatus {
    /** 쿠폰이 발급된 상태입니다. 사용 가능 여부는 만료 시각으로도 확인합니다. */
    ISSUED,
    /** 쿠폰 사용이 완료된 상태입니다. */
    USED,
    /** 발급 건에 만료가 기록되었음을 나타냅니다. */
    EXPIRED,
}
