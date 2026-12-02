package br.com.bws.amigosecreto;

import br.com.bws.amigosecreto.application.validation.AccountPassword;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AccountPasswordValidationTest {
    private record NewPassword(@AccountPassword String value) {}
    private record LoginPassword(@AccountPassword(strong=false) String value) {}
    @Test void rejectsNullMalformedUnicodeAndTooFewCodePoints() {
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var validator=factory.getValidator();
            for(String password:new String[]{null,"","Aa1!\ud800abcd","Aa1!😀bc","Abcdefg1\u0301"})
                assertThat(validator.validate(new NewPassword(password))).hasSize(1);
        }
    }
    @Test void loginTransportStillRejectsOversizedUtf8AndMalformedUnicode() {
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var validator=factory.getValidator();
            assertThat(validator.validate(new LoginPassword("          "))).isEmpty();
            assertThat(validator.validate(new LoginPassword("weakpassword"))).isEmpty();
            for(String password:new String[]{null,"","é".repeat(37),"a".repeat(73),"\ud800"})
                assertThat(validator.validate(new LoginPassword(password))).hasSize(1);
        }
    }
}
