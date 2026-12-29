package com.tiggle.core.auth.api;

/** 회원 탈퇴 가능 여부를 다른 도메인에서 검증하기 위한 공개 확장 포트 인터페이스입니다. */
public interface MemberWithdrawalGuard {

    /** 대상 회원의 탈퇴를 막는 사유가 있으면 도메인 예외를 던집니다. */
    void validateWithdrawable(Long memberId);
}
