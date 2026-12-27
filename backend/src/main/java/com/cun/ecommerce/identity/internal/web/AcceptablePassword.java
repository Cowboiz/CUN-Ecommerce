package com.cun.ecommerce.identity.internal.web;

import com.cun.ecommerce.identity.internal.application.PasswordPolicy;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** On the whole request, because the password is also compared with the email address. Reports the field "password". */
@Constraint(validatedBy = AcceptablePassword.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface AcceptablePassword {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Created by Spring. */
    class Validator implements ConstraintValidator<AcceptablePassword, RegisterRequest> {

        private final PasswordPolicy policy;

        Validator(PasswordPolicy policy) {
            this.policy = policy;
        }

        @Override
        public boolean isValid(RegisterRequest request, ConstraintValidatorContext context) {
            if (request.password() == null) {
                return true; // Reported by @NotNull.
            }
            var problem = policy.problemOf(request.password(), request.email());
            problem.ifPresent(text -> {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate(text)
                        .addPropertyNode("password")
                        .addConstraintViolation();
            });
            return problem.isEmpty();
        }
    }
}
