package com.microservice.product.infrastructure.web.controller;

import com.microservice.product.infrastructure.web.exception.InvalidIfMatchException;
import com.microservice.product.infrastructure.web.exception.PreconditionRequiredException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;

class ETagsTest {

    @ParameterizedTest(name = "If-Match \"{0}\" -> 428")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void aMissingOrBlankIfMatchRequiresThePrecondition(String ifMatch) {
        StepVerifier.create(ETags.expectedVersion(ifMatch))
                .expectError(PreconditionRequiredException.class)
                .verify();
    }

    @ParameterizedTest(name = "If-Match {0} -> 7")
    @ValueSource(strings = {"\"7\"", "W/\"7\"", "7", " \"7\" "})
    void acceptsStrongWeakAndBareVersions(String ifMatch) {
        StepVerifier.create(ETags.expectedVersion(ifMatch)).expectNext(7L).verifyComplete();
    }

    @ParameterizedTest(name = "If-Match {0} -> 400")
    @ValueSource(strings = {"\"abc\"", "*"})
    void aNonNumericVersionIsInvalid(String ifMatch) {
        StepVerifier.create(ETags.expectedVersion(ifMatch))
                .expectError(InvalidIfMatchException.class)
                .verify();
    }

    @org.junit.jupiter.api.Test
    void formatsTheVersionAsAStrongETag() {
        assertThat(ETags.of(3L)).isEqualTo("\"3\"");
    }
}
