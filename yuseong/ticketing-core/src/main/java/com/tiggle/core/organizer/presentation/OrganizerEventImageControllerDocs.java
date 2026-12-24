package com.tiggle.core.organizer.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 주최자 행사 이미지 업로드 및 등록 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Organizer Event Image", description = "주최자 행사 이미지 업로드 및 등록 API")
public interface OrganizerEventImageControllerDocs {

    @Operation(
            summary = "행사 이미지 Presigned PUT URL 발급",
            description = "소유 주최자가 허용된 이미지 타입과 크기, 행사당 최대 5장 제한을 통과한 이미지의 S3 Presigned PUT URL을 발급받습니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Presigned PUT URL 발급 성공"),
        @ApiResponse(responseCode = "400", description = "필수 입력 누락, 허용되지 않은 MIME 타입 또는 5MB 초과 파일 크기"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음 또는 타 주최자의 행사"),
        @ApiResponse(responseCode = "404", description = "행사를 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "행사당 최대 5장 이미지 등록 한도 초과"),
        @ApiResponse(responseCode = "502", description = "이미지 저장소와 통신하는 중 오류 발생")
    })
    PresignedImageUploadResponse issuePresignedUrl(
            @Parameter(hidden = true) Long organizerId,
            @Parameter(description = "이미지를 업로드할 행사 식별자", example = "10") Long eventId,
            CreateImagePresignedUrlRequest request);

    @Operation(
            summary = "행사 이미지 완료 등록",
            description = "클라이언트가 S3에 직접 업로드한 objectKey를 서버가 HeadObject로 검증한 뒤 행사 이미지로 연결합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "행사 이미지 등록 성공 및 Location 헤더 반환"),
        @ApiResponse(responseCode = "400", description = "객체 키 형식 오류, S3 미업로드 객체 또는 HeadObject 실제 타입과 크기 정책 위반"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음 또는 타 주최자의 행사"),
        @ApiResponse(responseCode = "404", description = "행사를 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "중복 객체 키, 행사당 5장 한도 초과 또는 동시 등록 충돌"),
        @ApiResponse(responseCode = "502", description = "이미지 저장소와 통신하는 중 오류 발생")
    })
    ResponseEntity<EventImageResponse> registerImage(
            @Parameter(hidden = true) Long organizerId,
            @Parameter(description = "이미지를 등록할 행사 식별자", example = "10") Long eventId,
            RegisterEventImageRequest request);
}
