package com.tiggle.core.organizer.domain;

import lombok.Builder;

/** 행사 수정 시 변경할 제목, 설명, 장소와 카테고리를 이름 기반으로 전달하는 도메인 값 객체입니다. */
@Builder
public record EventUpdateSpec(String title, String description, String venue, EventCategory category) {}
