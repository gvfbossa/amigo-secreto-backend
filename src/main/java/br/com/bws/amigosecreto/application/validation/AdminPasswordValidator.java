package br.com.bws.amigosecreto.application.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Mantém o texto exato: não normaliza, não apara e nunca trunca antes do BCrypt. */
public class AdminPasswordValidator implements ConstraintValidator<AdminPassword,String> {
    private static final Pattern SPECIAL=Pattern.compile("[\\p{P}\\p{S}]");
    private boolean strong;
    @Override public void initialize(AdminPassword annotation) { strong=annotation.strong(); }
    @Override public boolean isValid(String value,ConstraintValidatorContext context) {
        if(value==null || value.isEmpty() || !StandardCharsets.UTF_8.newEncoder().canEncode(value) ||
                value.getBytes(StandardCharsets.UTF_8).length>72) return false;
        if(!strong) return true; // Login aceita senhas legadas, inclusive espaços, sem nova complexidade.
        return value.codePointCount(0,value.length())>=8 &&
                value.codePoints().anyMatch(Character::isUpperCase) &&
                value.codePoints().anyMatch(Character::isLowerCase) &&
                value.codePoints().anyMatch(Character::isDigit) && SPECIAL.matcher(value).find();
    }
}
