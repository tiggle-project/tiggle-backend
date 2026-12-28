package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EventImageTest {

    private static final String VALID_UUID = "550e8400-e29b-41d4-a716-446655440000";
    private static final String VALID_OBJECT_KEY = "events/1/" + VALID_UUID + ".png";

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "image/png", "image/webp"})
    @DisplayName("허용된 MIME 타입과 5MB 이하 크기와 5장 미만이면 이미지를 생성한다")
    void createsImageWhenTypeSizeAndCountAreValid(String contentType) {
        EventImage image = EventImage.builder()
                .eventId(1L)
                .objectKey("events/1/" + VALID_UUID + ".jpg")
                .contentType(contentType)
                .fileSize(EventImage.MAX_FILE_SIZE_BYTES)
                .currentImageCount(4L)
                .build();

        assertThat(image.getEventId()).isEqualTo(1L);
        assertThat(image.getContentType()).isEqualTo(contentType);
        assertThat(image.getFileSize()).isEqualTo(EventImage.MAX_FILE_SIZE_BYTES);
    }

    @Test
    @DisplayName("허용되지 않은 MIME 타입은 거절된다")
    void rejectsDisallowedMimeType() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey(VALID_OBJECT_KEY)
                        .contentType("image/gif")
                        .fileSize(1024L)
                        .currentImageCount(0L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_TYPE);
    }

    @Test
    @DisplayName("파일 크기가 0 이하이거나 5MB를 초과하면 거절된다")
    void rejectsInvalidFileSize() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey(VALID_OBJECT_KEY)
                        .contentType("image/png")
                        .fileSize(0L)
                        .currentImageCount(0L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_SIZE);

        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey(VALID_OBJECT_KEY)
                        .contentType("image/png")
                        .fileSize(EventImage.MAX_FILE_SIZE_BYTES + 1)
                        .currentImageCount(0L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_SIZE);
    }

    @Test
    @DisplayName("행사당 이미지가 이미 5장이라면 추가 등록이 거절된다")
    void rejectsWhenEventImageLimitIsExceeded() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey(VALID_OBJECT_KEY)
                        .contentType("image/png")
                        .fileSize(1024L)
                        .currentImageCount(5L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("현재 이미지 개수가 누락되면 생성할 수 없다")
    void rejectsNullCurrentImageCount() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey(VALID_OBJECT_KEY)
                        .contentType("image/png")
                        .fileSize(1024L)
                        .build())
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("다른 행사의 프리픽스이거나 비어 있는 객체 키는 거절된다")
    void rejectsWrongPrefixOrEmptyObjectKey() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey("events/2/" + VALID_UUID + ".png")
                        .contentType("image/png")
                        .fileSize(1024L)
                        .currentImageCount(0L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_KEY);

        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey("events/1/")
                        .contentType("image/png")
                        .fileSize(1024L)
                        .currentImageCount(0L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_KEY);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "events/1/550e8400-e29b-41d4-a716-446655440000.jpg",
                "events/1/550e8400-e29b-41d4-a716-446655440000.png",
                "events/1/0190a1b2-c3d4-7e5f-8901-23456789abcd.webp"
            })
    @DisplayName("소문자 UUID와 허용 확장자 형식의 객체 키는 검증을 통과한다")
    void acceptsValidLowercaseUuidObjectKey(String validKey) {
        assertThat(EventImage.validateObjectKey(1L, validKey)).isEqualTo(validKey);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "events/1/../2/550e8400-e29b-41d4-a716-446655440000.png",
                "events/1//550e8400-e29b-41d4-a716-446655440000.png",
                "events/1/550e8400-e29b-41d4-a716-446655440000.png?x=1",
                "events/1/550e8400-e29b-41d4-a716-446655440000.png#fragment",
                "events/1/550e8400-e29b-41d4-a716-446655440000.html",
                "events/1/550e8400-e29b-41d4-a716-446655440000.gif",
                "events/1/550E8400-E29B-41D4-A716-446655440000.png",
                "events/1/poster.png",
                "events/1/550e8400-e29b-41d4-a716-446655440000.png\n"
            })
    @DisplayName("경로 순회나 특수문자나 비허용 확장자나 대문자 UUID나 임의 파일명은 거절된다")
    void rejectsMalformedOrUnsafeObjectKeys(String invalidKey) {
        assertThatThrownBy(() -> EventImage.validateObjectKey(1L, invalidKey))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_KEY);
    }

    @ParameterizedTest
    @CsvSource({"image/jpeg, jpg", "image/png, png", "image/webp, webp"})
    @DisplayName("허용된 MIME 타입으로 행사 프리픽스와 UUID가 포함된 객체 키를 생성한다")
    void generatesObjectKeyWithEventPrefixAndUuid(String contentType, String expectedExtension) {
        String objectKey = EventImage.generateObjectKey(42L, contentType);

        assertThat(objectKey).matches("^events/42/[0-9a-f-]{36}\\." + expectedExtension + "$");
        assertThat(EventImage.validateObjectKey(42L, objectKey)).isEqualTo(objectKey);
    }

    @Test
    @DisplayName("허용되지 않은 MIME 타입이나 null 행사 ID로는 객체 키를 생성할 수 없다")
    void rejectsGeneratingObjectKeyWithInvalidTypeOrNullEventId() {
        assertThatThrownBy(() -> EventImage.generateObjectKey(42L, "image/gif"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_TYPE);

        assertThatThrownBy(() -> EventImage.generateObjectKey(null, "image/jpeg"))
                .isInstanceOf(NullPointerException.class);
    }
}
