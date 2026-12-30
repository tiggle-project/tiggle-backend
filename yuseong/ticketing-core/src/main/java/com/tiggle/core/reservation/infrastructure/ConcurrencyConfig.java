package com.tiggle.core.reservation.infrastructure;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** ConcurrencyProperties 설정 프로퍼티를 스프링 빈으로 등록하는 구성 클래스입니다. */
@Configuration
@EnableConfigurationProperties(ConcurrencyProperties.class)
public class ConcurrencyConfig {}
