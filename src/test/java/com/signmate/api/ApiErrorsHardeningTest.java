package com.signmate.api;

import static org.assertj.core.api.Assertions.*;

import jakarta.validation.ConstraintViolationException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.*;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

class ApiErrorsHardeningTest {

    @Test
    void frameworkExceptionsKeepErrorBodyContract() {
        var errors = new ApiErrors();
        assertThat(
            errors
                .media(
                    new HttpMediaTypeNotSupportedException(
                        MediaType.TEXT_PLAIN,
                        java.util.List.of(MediaType.APPLICATION_JSON)
                    )
                )
                .getStatusCode()
                .value()
        ).isEqualTo(415);
        assertThat(
            errors.accept(new HttpMediaTypeNotAcceptableException("test")).getStatusCode().value()
        ).isEqualTo(406);
        var bad = errors.malformed(new ConstraintViolationException(Set.of()));
        assertThat(bad.getStatusCode().value()).isEqualTo(400);
        assertThat(((java.util.Map<?, ?>) bad.getBody()).containsKey("requestId")).isTrue();
        assertThat(
            errors.timeout(new AsyncRequestTimeoutException()).getStatusCode().value()
        ).isEqualTo(503);
    }
}
