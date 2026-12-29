package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReservationWithdrawalGuardTest {

    @Mock
    private ReservationRepository reservationRepository;

    @InjectMocks
    private ReservationWithdrawalGuard reservationWithdrawalGuard;

    @Test
    @DisplayName("진행 중인 예약(PENDING 또는 CONFIRMED)이 존재하면 ACTIVE_RESERVATION_EXISTS 예외를 던진다")
    void throwsConflictWhenActiveReservationExists() {
        Long memberId = 10L;
        given(reservationRepository.existsByMemberIdAndStatusIn(memberId, ReservationStatus.activeStatuses()))
                .willReturn(true);

        assertThatThrownBy(() -> reservationWithdrawalGuard.validateWithdrawable(memberId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS);

        verify(reservationRepository).existsByMemberIdAndStatusIn(memberId, ReservationStatus.activeStatuses());
    }

    @Test
    @DisplayName("진행 중인 예약이 없으면 예외 없이 탈퇴 검증을 통과한다")
    void passesWhenNoActiveReservationExists() {
        Long memberId = 20L;
        given(reservationRepository.existsByMemberIdAndStatusIn(memberId, ReservationStatus.activeStatuses()))
                .willReturn(false);

        assertThatCode(() -> reservationWithdrawalGuard.validateWithdrawable(memberId))
                .doesNotThrowAnyException();

        verify(reservationRepository).existsByMemberIdAndStatusIn(memberId, ReservationStatus.activeStatuses());
    }

    @Test
    @DisplayName("회원 식별자가 null이면 NullPointerException을 던진다")
    void throwsNullPointerExceptionWhenMemberIdIsNull() {
        assertThatThrownBy(() -> reservationWithdrawalGuard.validateWithdrawable(null))
                .isInstanceOf(NullPointerException.class);
    }
}
