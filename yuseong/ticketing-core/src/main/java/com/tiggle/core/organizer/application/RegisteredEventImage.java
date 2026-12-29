package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventImage;
import java.time.Instant;
import lombok.Builder;

/** 완료 등록된 행사 이미지 정보와 공개 URL을 담는 애플리케이션 결과 모델입니다. */
@Builder
public record RegisteredEventImage(
        Long id, Long eventId, String objectKey, String url, String contentType, Long fileSize, Instant createdAt) {

    public static RegisteredEventImage from(EventImage image, String url) {
        return RegisteredEventImage.builder()
                .id(image.getId())
                .eventId(image.getEventId())
                .objectKey(image.getObjectKey())
                .url(url)
                .contentType(image.getContentType())
                .fileSize(image.getFileSize())
                .createdAt(image.getCreatedAt())
                .build();
    }
}
