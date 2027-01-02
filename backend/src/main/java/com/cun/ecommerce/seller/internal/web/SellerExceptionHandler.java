package com.cun.ecommerce.seller.internal.web;

import com.cun.ecommerce.common.ErrorCode;
import com.cun.ecommerce.common.Problems;
import com.cun.ecommerce.seller.internal.application.ShopExistsException;
import com.cun.ecommerce.seller.internal.application.ShopNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Expected outcomes, so nothing is logged. Asked before the general handler, which would answer 500. */
@RestControllerAdvice(basePackageClasses = SellerExceptionHandler.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class SellerExceptionHandler {

    @ExceptionHandler(ShopExistsException.class)
    ResponseEntity<ProblemDetail> shopExists(HttpServletRequest request) {
        return problem(Problems.create(
                HttpStatus.CONFLICT, "SHOP_EXISTS", "This account already has a shop or an application.", request));
    }

    @ExceptionHandler(ShopNotFoundException.class)
    ResponseEntity<ProblemDetail> shopNotFound(HttpServletRequest request) {
        return problem(Problems.create(ErrorCode.NOT_FOUND, request));
    }

    private static ResponseEntity<ProblemDetail> problem(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
