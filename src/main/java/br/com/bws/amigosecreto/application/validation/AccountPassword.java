package br.com.bws.amigosecreto.application.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Target({ElementType.FIELD,ElementType.PARAMETER,ElementType.RECORD_COMPONENT,ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy=AccountPasswordValidator.class)
public @interface AccountPassword {
    String message() default "A senha deve ter pelo menos 8 caracteres, uma letra maiúscula, uma minúscula, um número e um caractere especial, com no máximo 72 bytes em UTF-8.";
    boolean strong() default true;
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
