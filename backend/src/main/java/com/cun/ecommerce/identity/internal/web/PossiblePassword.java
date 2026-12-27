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

/** Not empty, and something that a password hash can represent completely. Says nothing about its strength. */
@Constraint(validatedBy = PossiblePassword.Validator.class)
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@interface PossiblePassword {

    String message() default "is required";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PossiblePassword, String> {

        @Override
        public boolean isValid(String password, ConstraintValidatorContext context) {
            if (password == null) {
                return true; // Reported by @NotNull.
            }
            var problem = PasswordPolicy.whyImpossible(password);
            problem.ifPresent(text -> {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate(text).addConstraintViolation();
            });
            return problem.isEmpty() && !password.isEmpty();
        }
    }
}
