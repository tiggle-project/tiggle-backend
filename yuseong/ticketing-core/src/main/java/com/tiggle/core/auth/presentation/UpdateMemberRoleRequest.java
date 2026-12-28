package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.AssignableRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 관리자가 회원 권한을 부여하거나 회수할 때 전달하는 요청 DTO입니다. */
@Schema(description = "회원 권한 변경 요청")
public record UpdateMemberRoleRequest(
        @Schema(description = "변경할 권한 (BUYER 또는 ORGANIZER)", example = "ORGANIZER") @NotNull(message = "변경할 권한은 필수입니다.")
        AssignableRole role) {}
