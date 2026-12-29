package com.tiggle.core.organizer.application;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import java.util.Objects;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 주최자의 행사 이미지 Presigned URL 발급과 S3 HeadObject 검증 기반 이미지 등록을 처리하는 서비스입니다.
 * 외부 S3 네트워크 호출이 DB 커넥션을 점유하지 않도록 클래스 수준 트랜잭션을 두지 않고 쓰기 구간만 짧은 트랜잭션으로 분리합니다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizerEventImageService {

    private static final String DUPLICATE_OBJECT_KEY_CONSTRAINT = "uq_event_images_object_key";

    private final EventRepository eventRepository;
    private final EventImageRepository eventImageRepository;
    private final EventImageStorage eventImageStorage;
    private final EventImageUrlResolver eventImageUrlResolver;
    private final TransactionTemplate transactionTemplate;

    public PresignedImageUpload issuePresignedUrl(CreateImagePresignedUrlCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Long organizerId = Objects.requireNonNull(command.organizerId(), "organizerId must not be null");
        Long eventId = Objects.requireNonNull(command.eventId(), "eventId must not be null");

        Event event = findEventAndValidateOwner(organizerId, eventId);
        String contentType = EventImage.validateContentType(command.contentType());
        Long fileSize = EventImage.validateFileSize(command.fileSize());
        EventImage.validateImageLimit(eventImageRepository.countByEventId(event.getId()));

        String objectKey = EventImage.generateObjectKey(event.getId(), contentType);
        PresignedPutUrl presigned = eventImageStorage.presignPutObject(objectKey, contentType, fileSize);

        log.info(
                "행사 이미지 Presigned PUT URL을 발급했습니다. eventId={}, organizerId={}, objectKey={}, contentType={},"
                        + " fileSize={}",
                event.getId(),
                organizerId,
                objectKey,
                contentType,
                fileSize);

        return new PresignedImageUpload(
                presigned.uploadUrl(), objectKey, presigned.expiresAt(), presigned.requiredHeaders());
    }

    public RegisteredEventImage registerImage(RegisterEventImageCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Long organizerId = Objects.requireNonNull(command.organizerId(), "organizerId must not be null");
        Long eventId = Objects.requireNonNull(command.eventId(), "eventId must not be null");
        String objectKey = command.objectKey();

        Event event = findEventAndValidateOwner(organizerId, eventId);
        String validatedObjectKey = EventImage.validateObjectKey(event.getId(), objectKey);
        validateNotDuplicateKey(validatedObjectKey);
        EventImage.validateImageLimit(eventImageRepository.countByEventId(event.getId()));

        // 클라이언트가 선언한 메타데이터를 신뢰하지 않고 실제 S3 객체의 HeadObject 결과를 단일 진실 원천으로 검증합니다.
        UploadedImageMetadata metadata = eventImageStorage
                .headObject(validatedObjectKey)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.IMAGE_NOT_UPLOADED));
        String actualContentType = EventImage.validateContentType(metadata.contentType());
        Long actualFileSize = EventImage.validateFileSize(metadata.fileSize());

        VerifiedImageUpload verifiedUpload = VerifiedImageUpload.builder()
                .organizerId(organizerId)
                .eventId(event.getId())
                .objectKey(validatedObjectKey)
                .contentType(actualContentType)
                .fileSize(actualFileSize)
                .build();
        EventImage saved = saveEventImageInShortTransaction(verifiedUpload);
        String url = eventImageUrlResolver.resolve(saved.getObjectKey());

        log.info(
                "행사 이미지를 등록했습니다. imageId={}, eventId={}, organizerId={}, objectKey={}, contentType={}, fileSize={}",
                saved.getId(),
                saved.getEventId(),
                organizerId,
                saved.getObjectKey(),
                saved.getContentType(),
                saved.getFileSize());

        return RegisteredEventImage.from(saved, url);
    }

    private Event findEventAndValidateOwner(Long organizerId, Long eventId) {
        Event event = eventRepository
                .findById(eventId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));
        event.validateOwner(organizerId);
        return event;
    }

    private void validateNotDuplicateKey(String objectKey) {
        if (eventImageRepository.existsByObjectKey(objectKey)) {
            throw new BusinessException(OrganizerErrorCode.DUPLICATE_IMAGE_KEY);
        }
    }

    private EventImage saveEventImageInShortTransaction(VerifiedImageUpload upload) {
        try {
            EventImage saved = transactionTemplate.execute(status -> {
                // 행사당 5장 제한의 동시 등록 경합을 감지하기 위해 Event 버전을 강제 증가시키며 잠급니다.
                Event lockedEvent = eventRepository
                        .findByIdWithOptimisticForceIncrement(upload.eventId())
                        .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));
                lockedEvent.validateOwner(upload.organizerId());
                validateNotDuplicateKey(upload.objectKey());

                long currentImageCount = eventImageRepository.countByEventId(upload.eventId());
                EventImage image = EventImage.builder()
                        .eventId(upload.eventId())
                        .objectKey(upload.objectKey())
                        .contentType(upload.contentType())
                        .fileSize(upload.fileSize())
                        .currentImageCount(currentImageCount)
                        .build();
                return eventImageRepository.saveAndFlush(image);
            });
            return Objects.requireNonNull(saved, "saved EventImage must not be null");
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateObjectKeyViolation(ex)) {
                throw new BusinessException(OrganizerErrorCode.DUPLICATE_IMAGE_KEY);
            }
            throw ex;
        }
    }

    // 외래 키나 체크 제약 위반을 중복 키 오류로 오분류하지 않기 위해 원인 체인에서 uq_event_images_object_key만 판별합니다.
    private boolean isDuplicateObjectKeyViolation(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException constraintViolationException) {
                String constraintName = constraintViolationException.getConstraintName();
                if (constraintName != null) {
                    int lastDotIndex = constraintName.lastIndexOf('.');
                    String unqualifiedName =
                            lastDotIndex >= 0 ? constraintName.substring(lastDotIndex + 1) : constraintName;
                    if (DUPLICATE_OBJECT_KEY_CONSTRAINT.equalsIgnoreCase(unqualifiedName)) {
                        return true;
                    }
                }
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return false;
    }

    @Builder
    private record VerifiedImageUpload(
            Long organizerId, Long eventId, String objectKey, String contentType, Long fileSize) {}
}
