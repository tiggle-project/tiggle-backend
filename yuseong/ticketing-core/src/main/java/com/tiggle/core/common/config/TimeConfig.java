package com.tiggle.core.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 테스트에서 결정적인 시각 검증이 가능하도록 UTC 기준 Clock 빈을 제공합니다. */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
