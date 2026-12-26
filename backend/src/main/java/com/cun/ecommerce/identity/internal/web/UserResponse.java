package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.RegistrationService.Registered;
import com.cun.ecommerce.identity.internal.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/** What the owner of an account may see of it. The hash, status and security version stay in the server. */
@Schema(name = "User")
record UserResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String displayName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Role> roles) {

    static UserResponse of(Registered account) {
        return new UserResponse(
                account.id(),
                account.email(),
                account.displayName(),
                account.roles().stream().sorted().toList());
    }
}
