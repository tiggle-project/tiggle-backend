package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.Role;
import jakarta.validation.constraints.NotNull;

public record RoleChangeRequest(@NotNull Role role) {}
