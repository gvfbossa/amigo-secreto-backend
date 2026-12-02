package br.com.bws.amigosecreto.application.validation;

import br.com.bws.amigosecreto.application.dto.ApiDtos.GiftRange;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class GiftRangeValidator implements ConstraintValidator<ValidGiftRange,GiftRange> {
    @Override public boolean isValid(GiftRange input,ConstraintValidatorContext context) {
        if(input==null || input.minGiftAmount()==null || input.maxGiftAmount()==null ||
                input.maxGiftAmount().compareTo(input.minGiftAmount())>=0) return true;
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("maxGiftAmount").addConstraintViolation();
        return false;
    }
}
