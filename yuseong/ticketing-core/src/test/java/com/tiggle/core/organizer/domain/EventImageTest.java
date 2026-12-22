package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EventImageTest {

    private static final String VALID_UUID = "550e8400-e29b-41d4-a716-446655440000";
    private static final String VALID_OBJECT_KEY = "events/1/" + VALID_UUID + ".png";

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "image/png", "image/webp"})
    void 허용된_MIME_타입과_5MB_이하_크기와_5장_미만이면_이미지를_생성한다(String contentType) {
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
    void 허용되지_않은_MIME_타입은_거절된다() {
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
    void 파일_크기가_0_이하이거나_5MB를_초과하면_거절된다() {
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
    void 행사당_이미지가_이미_5장이라면_추가_등록이_거절된다() {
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
    void 현재_이미지_개수가_누락되면_생성할_수_없다() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey(VALID_OBJECT_KEY)
                        .contentType("image/png")
                        .fileSize(1024L)
                        .build())
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void 다른_행사의_프리픽스이거나_비어_있는_객체_키는_거절된다() {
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
    void 소문자_UUID와_허용_확장자_형식의_객체_키는_검증을_통과한다(String validKey) {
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
    void 경로_순회나_특수문자나_비허용_확장자나_대문자_UUID나_임의_파일명은_거절된다(String invalidKey) {
        assertThatThrownBy(() -> EventImage.validateObjectKey(1L, invalidKey))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_KEY);
    }

    @ParameterizedTest
    @CsvSource({"image/jpeg, jpg", "image/png, png", "image/webp, webp"})
    void 허용된_MIME_타입으로_행사_프리픽스와_UUID가_포함된_객체_키를_생성한다(String contentType, String expectedExtension) {
        String objectKey = EventImage.generateObjectKey(42L, contentType);

        assertThat(objectKey).matches("^events/42/[0-9a-f-]{36}\\." + expectedExtension + "$");
        assertThat(EventImage.validateObjectKey(42L, objectKey)).isEqualTo(objectKey);
    }

    @Test
    void 허용되지_않은_MIME_타입이나_null_행사_ID로는_객체_키를_생성할_수_없다() {
        assertThatThrownBy(() -> EventImage.generateObjectKey(42L, "image/gif"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_TYPE);

        assertThatThrownBy(() -> EventImage.generateObjectKey(null, "image/jpeg"))
                .isInstanceOf(NullPointerException.class);
    }
}
