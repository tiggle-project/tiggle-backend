package com.tiggle.core.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** WebMvcTest 등 슬라이스 테스트에서 JPA 빈 의존이 섞이지 않도록 엔티티 감사 설정을 분리합니다. */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {}
