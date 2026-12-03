package com.apiece.coupon.support

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI

/** REST 컨트롤러에서 발생한 [DomainException]을 공통 오류 응답으로 변환합니다. */
@RestControllerAdvice
class GlobalExceptionHandler {

    /** 예외의 HTTP 상태, 메시지, 오류 코드와 요청 URI를 [ProblemDetail]에 담습니다. */
    @ExceptionHandler(DomainException::class)
    fun handleDomain(
        ex: DomainException,
        request: HttpServletRequest,
    ): ResponseEntity<ProblemDetail> {
        val pd = ProblemDetail.forStatusAndDetail(ex.httpStatus, ex.message ?: "")
        pd.title = humanize(ex.code)
        pd.instance = URI.create(request.requestURI)
        pd.setProperty("code", ex.code)
        return ResponseEntity.status(ex.httpStatus).body(pd)
    }

    /** `ALREADY_ISSUED` 같은 오류 코드를 `Already Issued`처럼 읽기 쉬운 제목으로 바꿉니다. */
    private fun humanize(code: String): String =
        code.split('_').joinToString(" ") { it.lowercase().replaceFirstChar { c -> c.titlecase() } }
}
