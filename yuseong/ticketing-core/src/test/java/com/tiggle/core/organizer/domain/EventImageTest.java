package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EventImageTest {

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "image/png", "image/webp"})
    void 허용된_MIME_타입과_5MB_이하_크기와_5장_미만이면_이미지를_생성한다(String contentType) {
        EventImage image = EventImage.builder()
                .eventId(1L)
                .objectKey("events/1/550e8400-e29b-41d4-a716-446655440000.jpg")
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
                        .objectKey("events/1/test.gif")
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
                        .objectKey("events/1/test.png")
                        .contentType("image/png")
                        .fileSize(0L)
                        .currentImageCount(0L)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_SIZE);

        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey("events/1/test.png")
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
                        .objectKey("events/1/test.png")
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
                        .objectKey("events/1/test.png")
                        .contentType("image/png")
                        .fileSize(1024L)
                        .build())
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void 다른_행사의_프리픽스이거나_비어_있는_객체_키는_거절된다() {
        assertThatThrownBy(() -> EventImage.builder()
                        .eventId(1L)
                        .objectKey("events/2/test.png")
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
}
