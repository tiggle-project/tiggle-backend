package com.tiggle.core.organizer.application;

import lombok.Builder;

/** 행사 이미지 완료 등록 유스케이스 입력을 전달하는 애플리케이션 명령입니다. */
@Builder
public record RegisterEventImageCommand(Long organizerId, Long eventId, String objectKey) {}
