package com.tiggle.core.organizer.application;

/** S3 HeadObject 응답에서 확인한 실제 업로드 이미지의 MIME 타입과 크기입니다. */
public record UploadedImageMetadata(String contentType, long fileSize) {}
