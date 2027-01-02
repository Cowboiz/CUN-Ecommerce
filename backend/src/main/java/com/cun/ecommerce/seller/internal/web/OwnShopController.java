package com.cun.ecommerce.seller.internal.web;

import com.cun.ecommerce.common.CurrentUser;
import com.cun.ecommerce.seller.internal.application.OwnShopService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Always the shop of the account behind the session. */
@RestController
@SecurityRequirement(name = "session")
@ApiResponse(
        responseCode = "401",
        description = "UNAUTHENTICATED: nobody is logged in, or the login has ended during this request.")
class OwnShopController {

    private static final String SHOP = "/api/v1/seller/shop";

    private final OwnShopService shops;

    OwnShopController(OwnShopService shops) {
        this.shops = shops;
    }

    @Operation(
            operationId = "applyForShop",
            tags = "Shop",
            summary = "Apply for a shop",
            description =
                    "An admin decides about it. After a rejection, another application replaces name and description."
                            + " Gives no right to sell.")
    @ApiResponse(
            responseCode = "201",
            description = "The shop, which now waits for a decision.",
            headers =
                    @Header(
                            name = "Location",
                            description = "Where the owner can read the shop.",
                            schema = @Schema(type = "string")))
    @ApiResponse(
            responseCode = "403",
            description =
                    "ACCESS_DENIED: the account is no customer. CSRF_TOKEN_INVALID: get a new token and repeat once.")
    @ApiResponse(
            responseCode = "409",
            description = "SHOP_EXISTS: the account has a shop, or an application that waits.")
    @PostMapping(
            path = "/api/v1/shop-applications",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OwnShopResponse> apply(
            @Valid @RequestBody ShopApplicationRequest application, @Parameter(hidden = true) CurrentUser user) {
        var shop = shops.apply(user, application.name(), application.description());
        return ResponseEntity.created(URI.create(SHOP)).body(OwnShopResponse.of(shop));
    }

    @Operation(
            operationId = "ownShop",
            tags = "Shop",
            summary = "The own shop",
            description = "In every state, also for an account that may not sell yet.")
    @ApiResponse(responseCode = "200", description = "The shop.")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: the account has never applied for a shop.")
    @GetMapping(path = SHOP, produces = MediaType.APPLICATION_JSON_VALUE)
    OwnShopResponse own(@Parameter(hidden = true) CurrentUser user) {
        return OwnShopResponse.of(shops.of(user.accountId()));
    }
}
