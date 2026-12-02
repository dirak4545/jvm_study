package com.apiece.coupon.application

import com.apiece.coupon.domain.Issuance
import com.apiece.coupon.domain.IssuanceRepository
import com.apiece.coupon.domain.IssuanceStatus
import com.apiece.coupon.support.AlreadyUsedException
import com.apiece.coupon.support.ExpiredException
import com.apiece.coupon.support.IssuanceNotFoundException
import com.apiece.coupon.support.NotOwnerException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 사용자에게 발급된 쿠폰을 사용 처리하거나 발급 내역을 조회합니다. */
@Service
class IssuanceService(
    private val issuanceRepository: IssuanceRepository,
) {

    /**
     * 발급 건의 소유자와 저장된 상태를 확인하고, 만료 시각 전이면 사용 시각을 기록합니다.
     *
     * [Issuance.markUsed]로 변경한 상태와 시각은 트랜잭션 종료 시 JPA 변경 감지로 반영됩니다.
     *
     * @throws IssuanceNotFoundException [issuanceId]에 해당하는 발급 건이 없을 때 발생합니다.
     * @throws NotOwnerException [userId]가 발급 건의 소유자와 다를 때 발생합니다.
     * @throws AlreadyUsedException 이미 사용된 발급 건에 발생합니다.
     * @throws ExpiredException 만료 상태이거나 만료 시각에 도달한 발급 건에 발생합니다.
     */
    @Transactional
    fun use(issuanceId: Long, userId: Long): Issuance {
        val issuance = issuanceRepository.findById(issuanceId)
            .orElseThrow { IssuanceNotFoundException() }

        if (issuance.userId != userId) {
            throw NotOwnerException()
        }

        when (issuance.status) {
            IssuanceStatus.USED -> throw AlreadyUsedException()
            IssuanceStatus.EXPIRED -> throw ExpiredException()
            IssuanceStatus.ISSUED -> Unit
        }

        val now = LocalDateTime.now()
        if (issuance.isExpired(now)) {
            throw ExpiredException()
        }

        issuance.markUsed(now)
        return issuance
    }

    /** [userId]의 발급 내역을 상태와 관계없이 최신 발급순으로 조회합니다. */
    @Transactional(readOnly = true)
    fun findByUser(userId: Long): List<Issuance> =
        issuanceRepository.findByUserIdOrderByIssuedAtDesc(userId)
}
