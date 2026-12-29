package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class OrganizerEventImageServiceTest {

    private static final Long ORGANIZER_ID = 10L;
    private static final Long OTHER_ORGANIZER_ID = 20L;
    private static final Long EVENT_ID = 100L;
    private static final Long IMAGE_ID = 500L;
    private static final String VALID_OBJECT_KEY = "events/100/550e8400-e29b-41d4-a716-446655440000.png";
    private static final String PUBLIC_URL = "http://localhost:4566/tiggle-events/" + VALID_OBJECT_KEY;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventImageRepository eventImageRepository;

    @Mock
    private EventImageStorage eventImageStorage;

    @Mock
    private EventImageUrlResolver eventImageUrlResolver;

    private OrganizerEventImageService organizerEventImageService;

    @BeforeEach
    void setUp() {
        TransactionTemplate immediateTransactionTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                TransactionStatus status = new SimpleTransactionStatus();
                return action.doInTransaction(status);
            }
        };
        organizerEventImageService = new OrganizerEventImageService(
                eventRepository,
                eventImageRepository,
                eventImageStorage,
                eventImageUrlResolver,
                immediateTransactionTemplate);
    }

    @Test
    @DisplayName("소유 주최자가 허용 타입과 크기, 5장 미만 조건으로 요청하면 Presigned PUT URL을 발급한다")
    void issuesPresignedUrlSuccessfully() {
        Event event = createPersistedEvent();
        Instant expiresAt = Instant.parse("2026-12-21T10:05:00Z");
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(4L);
        given(eventImageStorage.presignPutObject(any(String.class), eq("image/png"), eq(1024L)))
                .willReturn(new PresignedPutUrl(
                        "http://localhost:4566/tiggle-events/presigned",
                        expiresAt,
                        Map.of("Content-Type", "image/png")));

        PresignedImageUpload result =
                organizerEventImageService.issuePresignedUrl(presignedUrlCommand(ORGANIZER_ID, "image/png", 1024L));

        assertThat(result.uploadUrl()).isEqualTo("http://localhost:4566/tiggle-events/presigned");
        assertThat(result.objectKey()).startsWith("events/" + EVENT_ID + "/").endsWith(".png");
        assertThat(result.expiresAt()).isEqualTo(expiresAt);
        assertThat(result.requiredHeaders()).containsEntry("Content-Type", "image/png");
    }

    @Test
    @DisplayName("허용되지 않은 MIME 타입으로 Presigned URL을 요청하면 INVALID_IMAGE_TYPE으로 거절한다")
    void rejectsPresignedUrlForUnsupportedContentType() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> organizerEventImageService.issuePresignedUrl(
                        presignedUrlCommand(ORGANIZER_ID, "image/gif", 1024L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_TYPE);

        verifyNoInteractions(eventImageStorage);
    }

    @Test
    @DisplayName("5MB를 초과하는 크기로 Presigned URL을 요청하면 INVALID_IMAGE_SIZE로 거절한다")
    void rejectsPresignedUrlForOversizedFile() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> organizerEventImageService.issuePresignedUrl(
                        presignedUrlCommand(ORGANIZER_ID, "image/jpeg", EventImage.MAX_FILE_SIZE_BYTES + 1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_SIZE);

        verifyNoInteractions(eventImageStorage);
    }

    @Test
    @DisplayName("이미 5장이 등록된 행사에 Presigned URL을 요청하면 EVENT_IMAGE_LIMIT_EXCEEDED로 거절한다")
    void rejectsPresignedUrlWhenImageLimitReached() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(5L);

        assertThatThrownBy(() -> organizerEventImageService.issuePresignedUrl(
                        presignedUrlCommand(ORGANIZER_ID, "image/webp", 2048L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED);

        verifyNoInteractions(eventImageStorage);
    }

    @Test
    @DisplayName("타 주최자가 Presigned URL을 요청하면 EVENT_FORBIDDEN으로 거절한다")
    void rejectsPresignedUrlForNonOwner() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> organizerEventImageService.issuePresignedUrl(
                        presignedUrlCommand(OTHER_ORGANIZER_ID, "image/png", 1024L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);

        verifyNoInteractions(eventImageRepository, eventImageStorage);
    }

    @Test
    @DisplayName("존재하지 않는 행사에 Presigned URL을 요청하면 EVENT_NOT_FOUND로 거절한다")
    void rejectsPresignedUrlWhenEventNotFound() {
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> organizerEventImageService.issuePresignedUrl(
                        presignedUrlCommand(ORGANIZER_ID, "image/png", 1024L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_NOT_FOUND);

        verifyNoInteractions(eventImageRepository, eventImageStorage);
    }

    @Test
    @DisplayName("S3 HeadObject 검증을 통과한 이미지를 완료 등록하면 DB에 저장하고 공개 URL을 반환한다")
    void registersImageSuccessfullyAfterHeadObjectVerification() {
        Event event = createPersistedEvent();
        Instant createdAt = Instant.parse("2026-12-21T10:00:00Z");
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(4L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY))
                .willReturn(Optional.of(new UploadedImageMetadata("image/png", 2048L)));
        given(eventImageRepository.saveAndFlush(any(EventImage.class))).willAnswer(invocation -> {
            EventImage image = invocation.getArgument(0);
            ReflectionTestUtils.setField(image, "id", IMAGE_ID);
            ReflectionTestUtils.setField(image, "createdAt", createdAt);
            return image;
        });
        given(eventImageUrlResolver.resolve(VALID_OBJECT_KEY)).willReturn(PUBLIC_URL);

        RegisteredEventImage result = organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY));

        assertThat(result.id()).isEqualTo(IMAGE_ID);
        assertThat(result.eventId()).isEqualTo(EVENT_ID);
        assertThat(result.objectKey()).isEqualTo(VALID_OBJECT_KEY);
        assertThat(result.url()).isEqualTo(PUBLIC_URL);
        assertThat(result.contentType()).isEqualTo("image/png");
        assertThat(result.fileSize()).isEqualTo(2048L);
        assertThat(result.createdAt()).isEqualTo(createdAt);
        verify(eventRepository).findByIdWithOptimisticForceIncrement(EVENT_ID);
        verify(eventImageRepository).saveAndFlush(any(EventImage.class));
    }

    @Test
    @DisplayName("S3에 업로드되지 않은 objectKey를 등록하면 IMAGE_NOT_UPLOADED로 거절한다")
    void rejectsRegisterWhenObjectNotUploadedToS3() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(0L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY)).willReturn(Optional.empty());

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.IMAGE_NOT_UPLOADED);
    }

    @Test
    @DisplayName("다른 행사의 프리픽스를 가진 objectKey로 등록하면 INVALID_IMAGE_KEY로 거절한다")
    void rejectsRegisterWhenObjectKeyBelongsToAnotherEvent() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() ->
                        organizerEventImageService.registerImage(registerCommand("events/999/other-event-image.png")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_KEY);

        verifyNoInteractions(eventImageStorage);
    }

    @Test
    @DisplayName("이미 등록된 objectKey를 중복 등록하면 DUPLICATE_IMAGE_KEY로 거절한다")
    void rejectsRegisterWhenObjectKeyAlreadyExists() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(true);

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.DUPLICATE_IMAGE_KEY);

        verifyNoInteractions(eventImageStorage);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"uq_event_images_object_key", "public.uq_event_images_object_key", "UQ_EVENT_IMAGES_OBJECT_KEY"})
    @DisplayName("동시 등록으로 uq_event_images_object_key 유니크 제약 위반이 발생하면 DUPLICATE_IMAGE_KEY로 변환해 거절한다")
    void convertsUniqueConstraintViolationToDuplicateImageKey(String constraintName) {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(0L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY))
                .willReturn(Optional.of(new UploadedImageMetadata("image/png", 1024L)));
        ConstraintViolationException hibernateException =
                new ConstraintViolationException("duplicate object_key", new SQLException("duplicate"), constraintName);
        given(eventImageRepository.saveAndFlush(any(EventImage.class)))
                .willThrow(new DataIntegrityViolationException("wrapped", new RuntimeException(hibernateException)));

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.DUPLICATE_IMAGE_KEY);
    }

    @Test
    @DisplayName("다른 DB 제약 조건 위반은 DUPLICATE_IMAGE_KEY로 변환하지 않고 원래 DataIntegrityViolationException을 전파한다")
    void propagatesDataIntegrityViolationForOtherConstraint() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(0L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY))
                .willReturn(Optional.of(new UploadedImageMetadata("image/png", 1024L)));
        ConstraintViolationException foreignKeyViolation =
                new ConstraintViolationException("fk violation", new SQLException("fk"), "fk_event_images_event_id");
        DataIntegrityViolationException originalException =
                new DataIntegrityViolationException("fk violation", foreignKeyViolation);
        given(eventImageRepository.saveAndFlush(any(EventImage.class))).willThrow(originalException);

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isSameAs(originalException);
    }

    @Test
    @DisplayName("ConstraintViolationException이 아닌 원인의 DataIntegrityViolationException은 원래 예외를 그대로 전파한다")
    void propagatesDataIntegrityViolationWithoutHibernateConstraintViolation() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(0L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY))
                .willReturn(Optional.of(new UploadedImageMetadata("image/png", 1024L)));
        DataIntegrityViolationException originalException =
                new DataIntegrityViolationException("generic integrity error", new SQLException("not null"));
        given(eventImageRepository.saveAndFlush(any(EventImage.class))).willThrow(originalException);

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isSameAs(originalException);
    }

    @Test
    @DisplayName("HeadObject에서 확인한 실제 MIME 타입이 허용 외이면 INVALID_IMAGE_TYPE으로 거절한다")
    void rejectsRegisterWhenHeadObjectReturnsUnsupportedContentType() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(0L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY))
                .willReturn(Optional.of(new UploadedImageMetadata("application/pdf", 1024L)));

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_TYPE);
    }

    @Test
    @DisplayName("HeadObject에서 확인한 실제 파일 크기가 5MB를 초과하면 INVALID_IMAGE_SIZE로 거절한다")
    void rejectsRegisterWhenHeadObjectReturnsOversizedFile() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(0L);
        given(eventImageStorage.headObject(VALID_OBJECT_KEY))
                .willReturn(Optional.of(new UploadedImageMetadata("image/png", EventImage.MAX_FILE_SIZE_BYTES + 1)));

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_IMAGE_SIZE);
    }

    @Test
    @DisplayName("이미 5장이 등록된 행사에 완료 등록을 요청하면 EVENT_IMAGE_LIMIT_EXCEEDED로 거절한다")
    void rejectsRegisterWhenImageLimitAlreadyReached() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventImageRepository.existsByObjectKey(VALID_OBJECT_KEY)).willReturn(false);
        given(eventImageRepository.countByEventId(EVENT_ID)).willReturn(5L);

        assertThatThrownBy(() -> organizerEventImageService.registerImage(registerCommand(VALID_OBJECT_KEY)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED);

        verifyNoInteractions(eventImageStorage);
    }

    private CreateImagePresignedUrlCommand presignedUrlCommand(Long organizerId, String contentType, Long fileSize) {
        return CreateImagePresignedUrlCommand.builder()
                .organizerId(organizerId)
                .eventId(EVENT_ID)
                .contentType(contentType)
                .fileSize(fileSize)
                .build();
    }

    private RegisterEventImageCommand registerCommand(String objectKey) {
        return RegisterEventImageCommand.builder()
                .organizerId(ORGANIZER_ID)
                .eventId(EVENT_ID)
                .objectKey(objectKey)
                .build();
    }

    private Event createPersistedEvent() {
        Event event = Event.builder()
                .organizerId(ORGANIZER_ID)
                .title("티글 콘서트")
                .description("설명")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build();
        ReflectionTestUtils.setField(event, "id", EVENT_ID);
        return event;
    }
}
