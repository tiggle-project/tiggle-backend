package com.tiggle.core.organizer.application;

import java.util.Optional;

/** 행사 이미지 업로드를 위한 S3 Presigned PUT URL 발급과 객체 메타데이터 조회 포트입니다. */
public interface EventImageStorage {

    PresignedPutUrl presignPutObject(String objectKey, String contentType, long fileSize);

    Optional<UploadedImageMetadata> headObject(String objectKey);
}
