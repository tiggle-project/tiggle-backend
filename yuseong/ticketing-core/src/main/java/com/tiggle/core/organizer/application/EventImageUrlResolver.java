package com.tiggle.core.organizer.application;

/** 저장된 행사 이미지의 객체 키로부터 외부 공개 절대 URL을 조합하는 포트입니다. */
public interface EventImageUrlResolver {

    String resolve(String objectKey);
}
