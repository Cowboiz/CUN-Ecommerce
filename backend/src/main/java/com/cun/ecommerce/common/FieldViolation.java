package com.cun.ecommerce.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

/** One entry of "errors". Never contains the rejected value. The field is absent when the whole object is wrong. */
@JsonInclude(JsonInclude.Include.NON_NULL)
record FieldViolation(String field, String message) {

    static final String WRONG_FORMAT = "has the wrong format";

    static FieldViolation of(ObjectError error) {
        if (error instanceof FieldError field) {
            // Spring's own text for a failed conversion contains the value and Java class names.
            return new FieldViolation(
                    field.getField(), field.isBindingFailure() ? WRONG_FORMAT : field.getDefaultMessage());
        }
        return new FieldViolation(null, error.getDefaultMessage());
    }
}
