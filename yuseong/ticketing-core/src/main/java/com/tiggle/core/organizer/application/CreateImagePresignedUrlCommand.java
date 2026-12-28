package com.tiggle.core.organizer.application;

import lombok.Builder;

/** 행사 이미지 Presigned PUT URL 발급 요청을 전달하는 애플리케이션 명령입니다. */
@Builder
public record CreateImagePresignedUrlCommand(Long organizerId, Long eventId, String contentType, Long fileSize) {}
