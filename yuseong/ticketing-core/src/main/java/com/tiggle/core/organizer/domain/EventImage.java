package com.tiggle.core.organizer.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import com.tiggle.core.common.error.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "event_images")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventImage extends BaseTimeEntity {

    public static final int MAX_IMAGES_PER_EVENT = 5;
    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    public static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private static final Map<String, String> CONTENT_TYPE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp");
    private static final int MAX_OBJECT_KEY_LENGTH = 512;
    private static final Pattern OBJECT_KEY_SUFFIX_PATTERN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "object_key", nullable = false, length = MAX_OBJECT_KEY_LENGTH)
    private String objectKey;

    @Column(name = "content_type", nullable = false, length = 50)
    private String contentType;

    @Column(name = "file_size", nullable = false)
    private Long fileSize;

    @Builder
    private EventImage(Long eventId, String objectKey, String contentType, Long fileSize, Long currentImageCount) {
        validateImageLimit(Objects.requireNonNull(currentImageCount, "currentImageCount must not be null"));
        this.eventId = Objects.requireNonNull(eventId, "eventId must not be null");
        this.objectKey = validateObjectKey(eventId, objectKey);
        this.contentType = validateContentType(contentType);
        this.fileSize = validateFileSize(fileSize);
    }

    public static void validateImageLimit(long currentImageCount) {
        if (currentImageCount >= MAX_IMAGES_PER_EVENT) {
            throw new BusinessException(OrganizerErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED);
        }
    }

    public static String validateContentType(String contentType) {
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new BusinessException(OrganizerErrorCode.INVALID_IMAGE_TYPE);
        }
        return contentType;
    }

    public static Long validateFileSize(Long fileSize) {
        if (fileSize == null || fileSize <= 0 || fileSize > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException(OrganizerErrorCode.INVALID_IMAGE_SIZE);
        }
        return fileSize;
    }

    public static String generateObjectKey(Long eventId, String contentType) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        String validatedContentType = validateContentType(contentType);
        String extension = CONTENT_TYPE_EXTENSIONS.get(validatedContentType);
        return "events/" + eventId + "/" + UUID.randomUUID() + "." + extension;
    }

    public static String validateObjectKey(Long eventId, String objectKey) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        if (objectKey == null || objectKey.isBlank() || objectKey.length() > MAX_OBJECT_KEY_LENGTH) {
            throw new BusinessException(OrganizerErrorCode.INVALID_IMAGE_KEY);
        }
        String expectedPrefix = "events/" + eventId + "/";
        if (!objectKey.startsWith(expectedPrefix)) {
            throw new BusinessException(OrganizerErrorCode.INVALID_IMAGE_KEY);
        }
        // 경로 순회, 특수 문자, 비허용 확장자, 대문자 UUID 및 개행 삽입을 차단하기 위해 발급 형식 전체 일치로 검증합니다.
        String suffix = objectKey.substring(expectedPrefix.length());
        if (!OBJECT_KEY_SUFFIX_PATTERN.matcher(suffix).matches()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_IMAGE_KEY);
        }
        return objectKey;
    }
}
