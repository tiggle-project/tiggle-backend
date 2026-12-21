package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventImage;
import java.time.Instant;

/** 완료 등록된 행사 이미지 정보와 공개 URL을 담는 애플리케이션 결과 모델입니다. */
public record RegisteredEventImage(
        Long id, Long eventId, String objectKey, String url, String contentType, Long fileSize, Instant createdAt) {

    public static RegisteredEventImage from(EventImage image, String url) {
        return new RegisteredEventImage(
                image.getId(),
                image.getEventId(),
                image.getObjectKey(),
                url,
                image.getContentType(),
                image.getFileSize(),
                image.getCreatedAt());
    }
}
