package com.tiggle.core.common;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    // 1. 현재 시각을 한곳에서 주입해 테스트에서 바꿀 수 있게 함
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
