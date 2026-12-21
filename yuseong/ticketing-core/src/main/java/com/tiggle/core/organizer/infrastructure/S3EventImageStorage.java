package com.tiggle.core.organizer.infrastructure;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.application.EventImageStorage;
import com.tiggle.core.organizer.application.PresignedPutUrl;
import com.tiggle.core.organizer.application.UploadedImageMetadata;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/** AWS SDK v2 기반으로 행사 이미지 Presigned PUT URL 발급과 HeadObject 조회를 수행합니다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class S3EventImageStorage implements EventImageStorage {

    private static final String HEADER_CONTENT_TYPE = "Content-Type";

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final S3Properties s3Properties;

    @Override
    public PresignedPutUrl presignPutObject(String objectKey, String contentType, long fileSize) {
        try {
            // Content-Type과 Content-Length를 모두 서명에 포함해 업로드 단계에서 위변조와 용량 초과를 1차 차단합니다.
            PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                    .bucket(s3Properties.bucket())
                    .key(objectKey)
                    .contentType(contentType)
                    .contentLength(fileSize)
                    .build();
            PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                    .signatureDuration(s3Properties.presignedUrlExpiration())
                    .putObjectRequest(putObjectRequest)
                    .build();
            PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(presignRequest);
            return new PresignedPutUrl(
                    presigned.url().toString(), presigned.expiration(), Map.of(HEADER_CONTENT_TYPE, contentType));
        } catch (SdkException e) {
            log.error("S3 Presigned PUT URL 발급에 실패했습니다. bucket={}, objectKey={}", s3Properties.bucket(), objectKey, e);
            throw new BusinessException(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
        }
    }

    @Override
    public Optional<UploadedImageMetadata> headObject(String objectKey) {
        try {
            HeadObjectRequest request = HeadObjectRequest.builder()
                    .bucket(s3Properties.bucket())
                    .key(objectKey)
                    .build();
            HeadObjectResponse response = s3Client.headObject(request);
            long contentLength = response.contentLength() == null ? 0L : response.contentLength();
            return Optional.of(new UploadedImageMetadata(response.contentType(), contentLength));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == HttpStatus.NOT_FOUND.value()) {
                return Optional.empty();
            }
            log.error(
                    "S3 HeadObject 요청이 실패했습니다. bucket={}, objectKey={}, statusCode={}",
                    s3Properties.bucket(),
                    objectKey,
                    e.statusCode(),
                    e);
            throw new BusinessException(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
        } catch (SdkException e) {
            log.error("S3 HeadObject 통신 중 오류가 발생했습니다. bucket={}, objectKey={}", s3Properties.bucket(), objectKey, e);
            throw new BusinessException(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
        }
    }
}
