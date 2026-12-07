package com.apiece.coupon.support

import org.springframework.http.HttpStatus

/**
 * 쿠폰 업무 규칙을 위반했을 때 발생하는 예외의 공통 타입입니다.
 *
 * @property code API 클라이언트가 오류 유형을 구분하는 데 사용하는 코드입니다.
 * @property httpStatus 이 오류를 응답할 때 사용할 HTTP 상태입니다.
 */
sealed class DomainException(
    val code: String,
    val httpStatus: HttpStatus,
    message: String,
) : RuntimeException(message)

/** 요청한 ID의 쿠폰 행사가 없을 때 발생합니다. */
class CouponNotFoundException(message: String = "쿠폰 행사를 찾을 수 없습니다") :
    DomainException("COUPON_NOT_FOUND", HttpStatus.NOT_FOUND, message)

/** 발급 시작 시각 전에 쿠폰 발급을 요청했을 때 발생합니다. */
class NotStartedException(message: String = "발급이 아직 시작되지 않았습니다") :
    DomainException("NOT_STARTED", HttpStatus.CONFLICT, message)

/** 쿠폰 행사의 발급 수량이 총 발급 한도에 도달했을 때 발생합니다. */
class SoldOutException(message: String = "쿠폰이 매진되었습니다") :
    DomainException("SOLD_OUT", HttpStatus.CONFLICT, message)

/** 같은 사용자가 같은 행사의 쿠폰을 다시 발급받으려 할 때 발생합니다. */
class AlreadyIssuedException(message: String = "이미 발급된 쿠폰입니다") :
    DomainException("ALREADY_ISSUED", HttpStatus.CONFLICT, message)

/** 요청한 ID의 쿠폰 발급 건이 없을 때 발생합니다. */
class IssuanceNotFoundException(message: String = "발급 내역을 찾을 수 없습니다") :
    DomainException("ISSUANCE_NOT_FOUND", HttpStatus.NOT_FOUND, message)

/** 요청 사용자가 다른 사용자에게 발급된 쿠폰을 사용하려 할 때 발생합니다. */
class NotOwnerException(message: String = "본인의 쿠폰이 아닙니다") :
    DomainException("NOT_OWNER", HttpStatus.FORBIDDEN, message)

/** 사용이 완료된 쿠폰을 다시 사용하려 할 때 발생합니다. */
class AlreadyUsedException(message: String = "이미 사용된 쿠폰입니다") :
    DomainException("ALREADY_USED", HttpStatus.CONFLICT, message)

/** 만료 상태이거나 만료 시각에 도달한 쿠폰을 사용하려 할 때 발생합니다. */
class ExpiredException(message: String = "유효기간이 만료된 쿠폰입니다") :
    DomainException("EXPIRED", HttpStatus.CONFLICT, message)

/** 발급 대기 큐(실행기 큐)가 일시적으로 가득 찼을 때 발생합니다. */
class QueueFullException(message: String = "발급 큐가 일시적으로 가득 찼습니다") :
    DomainException("QUEUE_FULL", HttpStatus.SERVICE_UNAVAILABLE, message)
