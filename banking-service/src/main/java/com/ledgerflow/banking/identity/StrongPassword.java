package com.ledgerflow.banking.identity;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = StrongPassword.Validator.class)
@interface StrongPassword {

    String message() default "must be 10 to 72 characters and contain a letter and a digit";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<StrongPassword, String> {

        private static final int MINIMUM_LENGTH = 10;

        @Override
        public boolean isValid(String password, ConstraintValidatorContext context) {
            if (password == null) {
                return true;
            }
            // BCrypt ignores everything after 72 bytes, so longer input would be silently truncated.
            return password.length() >= MINIMUM_LENGTH
                    && password.getBytes(StandardCharsets.UTF_8).length <= AuthController.MAXIMUM_BCRYPT_BYTES
                    && password.chars().anyMatch(Character::isLetter)
                    && password.chars().anyMatch(Character::isDigit);
        }
    }
}
