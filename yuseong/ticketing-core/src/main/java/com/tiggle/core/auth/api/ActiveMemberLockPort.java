package com.tiggle.core.auth.api;

/** 다른 도메인의 쓰기 트랜잭션이 회원 행을 잠그고 활성 상태를 검증할 때 사용하는 공개 창구 인터페이스입니다. */
public interface ActiveMemberLockPort {

    /** 대상 회원의 행에 비관적 쓰기 락을 획득하고, 존재하지 않거나 탈퇴한 상태이면 인증 도메인 예외를 던집니다. */
    void lockActiveMember(Long memberId);
}
