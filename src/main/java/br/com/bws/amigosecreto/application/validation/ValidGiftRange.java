package br.com.bws.amigosecreto.application.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Target({ElementType.TYPE,ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy=GiftRangeValidator.class)
public @interface ValidGiftRange {
    String message() default "O valor máximo do presente não pode ser inferior ao valor mínimo.";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
