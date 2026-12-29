package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.AccountDetails;
import com.cun.ecommerce.identity.internal.application.AddressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Always the addresses of the account behind the session, whatever its roles are. */
@RestController
@SecurityRequirement(name = "session")
@ApiResponse(
        responseCode = "401",
        description = "UNAUTHENTICATED: nobody is logged in, or the login has ended during this request.")
class AddressController {

    private static final String PATH = "/api/v1/me/addresses";
    private static final String NOT_FOUND = "NOT_FOUND: missing, or the address of somebody else.";

    private final AddressService addresses;
    private final AccountSession session;

    AddressController(AddressService addresses, AccountSession session) {
        this.addresses = addresses;
        this.session = session;
    }

    @Operation(operationId = "listAddresses", tags = "Account", summary = "All delivery addresses")
    @ApiResponse(responseCode = "200", description = "The addresses, also if there are none.")
    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    AddressResponse.Items list(@Parameter(hidden = true) @AuthenticationPrincipal AccountDetails account) {
        return new AddressResponse.Items(
                addresses.list(account.id()).stream().map(AddressResponse::of).toList());
    }

    @Operation(
            operationId = "addAddress",
            tags = "Account",
            summary = "Add a delivery address",
            description = "The first one is always the default. A new default replaces the old one.")
    @ApiResponse(
            responseCode = "201",
            description = "The stored address.",
            headers =
                    @Header(
                            name = "Location",
                            description = "Where the address can be changed and deleted.",
                            schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "409", description = "ADDRESS_LIMIT_REACHED: the account has 20 addresses.")
    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AddressResponse> add(@Valid @RequestBody AddressRequest address, HttpServletRequest request) {
        var added = addresses.add(session.login(request), address.content());
        return ResponseEntity.created(URI.create(PATH + "/" + added.id())).body(AddressResponse.of(added));
    }

    @Operation(
            operationId = "replaceAddress",
            tags = "Account",
            summary = "Replace a delivery address",
            description = "Every value, also `isDefault`: without it, the address is no longer the default.")
    @ApiResponse(responseCode = "200", description = "The stored address.")
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @PutMapping(
            path = PATH + "/{id}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AddressResponse replace(
            @PathVariable UUID id, @Valid @RequestBody AddressRequest address, HttpServletRequest request) {
        return AddressResponse.of(addresses.replace(session.login(request), id, address.content()));
    }

    @Operation(
            operationId = "deleteAddress",
            tags = "Account",
            summary = "Delete a delivery address",
            description = "After the default is deleted, there is none until the user chooses one.")
    @ApiResponse(responseCode = "204", description = "Deleted.")
    @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: the ID is no UUID.")
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @DeleteMapping(PATH + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id, HttpServletRequest request) {
        addresses.delete(session.login(request), id);
    }
}
