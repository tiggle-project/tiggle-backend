package com.tiggle.core.auth.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

/** 현재 인증된 회원의 식별자(memberId)를 컨트롤러 파라미터로 주입받는 공개 메타 어노테이션입니다. */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@AuthenticationPrincipal(expression = "memberId")
public @interface CurrentMemberId {}
