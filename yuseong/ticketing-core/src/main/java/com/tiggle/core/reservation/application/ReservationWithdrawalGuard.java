package com.tiggle.core.reservation.application;

import com.tiggle.core.auth.api.MemberWithdrawalGuard;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원 탈퇴 시 진행 중인 예약이 남아 있는지 검증하는 탈퇴 가드 구현체입니다. */
@Service
@RequiredArgsConstructor
public class ReservationWithdrawalGuard implements MemberWithdrawalGuard {

    private final ReservationRepository reservationRepository;

    @Override
    @Transactional(readOnly = true)
    public void validateWithdrawable(Long memberId) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        if (reservationRepository.existsByMemberIdAndStatusIn(memberId, ReservationStatus.activeStatuses())) {
            throw new BusinessException(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS);
        }
    }
}
