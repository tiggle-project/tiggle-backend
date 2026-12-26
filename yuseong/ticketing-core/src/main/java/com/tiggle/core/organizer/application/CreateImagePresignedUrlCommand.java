package com.tiggle.core.organizer.application;

/** 행사 이미지 Presigned PUT URL 발급 요청을 전달하는 애플리케이션 명령입니다. */
public record CreateImagePresignedUrlCommand(String contentType, Long fileSize) {}
