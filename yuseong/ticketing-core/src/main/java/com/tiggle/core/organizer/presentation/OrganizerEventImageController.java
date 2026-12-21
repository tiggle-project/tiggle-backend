package com.tiggle.core.organizer.presentation;

import com.tiggle.core.auth.api.CurrentMemberId;
import com.tiggle.core.organizer.application.OrganizerEventImageService;
import com.tiggle.core.organizer.application.PresignedImageUpload;
import com.tiggle.core.organizer.application.RegisteredEventImage;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 주최자의 행사 이미지 Presigned URL 발급과 완료 등록 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/organizer/events/{eventId}/images")
@RequiredArgsConstructor
public class OrganizerEventImageController implements OrganizerEventImageControllerDocs {

    private final OrganizerEventImageService organizerEventImageService;

    @Override
    @PostMapping("/presigned-url")
    public PresignedImageUploadResponse issuePresignedUrl(
            @CurrentMemberId Long organizerId,
            @PathVariable Long eventId,
            @Valid @RequestBody CreateImagePresignedUrlRequest request) {
        PresignedImageUpload upload =
                organizerEventImageService.issuePresignedUrl(organizerId, eventId, request.toCommand());
        return PresignedImageUploadResponse.from(upload);
    }

    @Override
    @PostMapping
    public ResponseEntity<EventImageResponse> registerImage(
            @CurrentMemberId Long organizerId,
            @PathVariable Long eventId,
            @Valid @RequestBody RegisterEventImageRequest request) {
        RegisteredEventImage registered =
                organizerEventImageService.registerImage(organizerId, eventId, request.objectKey());
        return ResponseEntity.created(URI.create("/api/v1/events/" + registered.eventId()))
                .body(EventImageResponse.from(registered));
    }
}
