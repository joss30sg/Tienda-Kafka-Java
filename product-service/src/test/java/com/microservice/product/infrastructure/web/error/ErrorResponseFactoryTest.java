package com.microservice.product.infrastructure.web.error;

import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.exception.InvalidProductException;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static com.microservice.product.ProductFixtures.FIXED_INSTANT;
import static org.assertj.core.api.Assertions.assertThat;

class ErrorResponseFactoryTest {

    private final ErrorResponseFactory factory = new ErrorResponseFactory(FIXED_CLOCK);

    @Test
    void mapsDomainErrorsToHttpStatus() {
        assertThat(factory.resolveStatus(new ProductNotFoundException(1L))).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(factory.resolveStatus(new DuplicateProductCodeException("X"))).isEqualTo(HttpStatus.CONFLICT);
        assertThat(factory.resolveStatus(new InvalidProductException("x"))).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(factory.resolveStatus(new ServerWebInputException("x"))).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(factory.resolveStatus(new ResponseStatusException(HttpStatus.NOT_FOUND))).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(factory.resolveStatus(new IllegalStateException())).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void buildsStandardBodyWithValidationDetails() throws NoSuchMethodException {
        BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "productRequest");
        result.addError(new FieldError("productRequest", "code", "es obligatorio"));
        MethodParameter parameter = new MethodParameter(
                ErrorResponseFactoryTest.class.getDeclaredMethod("buildsStandardBodyWithValidationDetails"), -1);

        ErrorResponse body = factory.create(
                new WebExchangeBindException(parameter, result), "POST", "/api/v1/products");

        assertThat(body.timestamp()).isEqualTo(FIXED_INSTANT);
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.title()).isEqualTo("Bad Request");
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.INVALID_REQUEST);
        assertThat(body.instance()).isEqualTo("/api/v1/products");
        assertThat(body.errors()).containsExactly("code: es obligatorio");
    }

    @Test
    void malformedBodyUsesSafeMessage() {
        ErrorResponse body = factory.create(new ServerWebInputException("JSON parse error: Unexpected character"), "POST", "/x");

        assertThat(body.status()).isEqualTo(400);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.MALFORMED_BODY).doesNotContain("parse");
    }

    @Test
    void invalidUrlParameterNamesTheFieldInsteadOfBlamingTheBody() throws NoSuchMethodException {
        MethodParameter id = new MethodParameter(Sample.class.getDeclaredMethod("find", Long.class), 0);
        id.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());

        ErrorResponse body = factory.create(
                new ServerWebInputException("Type mismatch.", id, new TypeMismatchException("<script>", Long.class)),
                "GET", "/api/v1/products/abc");

        assertThat(body.status()).isEqualTo(400);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.INVALID_REQUEST);
        assertThat(body.errors()).containsExactly("id: debe ser un número entero");
        assertThat(body.errors().toString()).doesNotContain("<script>");
    }

    @Test
    void aTypeMismatchWithoutParameterIsTreatedAsAMalformedBody() {
        ErrorResponse body = factory.create(
                new ServerWebInputException("Type mismatch.", null, new TypeMismatchException("abc", Long.class)),
                "POST", "/x");

        assertThat(body.status()).isEqualTo(400);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.MALFORMED_BODY);
        assertThat(body.errors()).isEmpty();
    }

    @Test
    void describesTheExpectedFormatByType() {
        assertThat(ErrorResponseFactory.expectedFormat(Long.class)).isEqualTo("debe ser un número entero");
        assertThat(ErrorResponseFactory.expectedFormat(int.class)).isEqualTo("debe ser un número entero");
        assertThat(ErrorResponseFactory.expectedFormat(java.time.LocalDate.class)).isEqualTo("tiene un formato inválido");
        assertThat(ErrorResponseFactory.expectedFormat(null)).isEqualTo("tiene un formato inválido");
    }

    @SuppressWarnings("unused")
    private static final class Sample {
        void find(Long id) {
        }
    }

    @Test
    void neverLeaksInternalMessagesOnServerErrors() {
        ErrorResponse body = factory.create(new IllegalStateException("password=secret at db"), "GET", "/x");

        assertThat(body.status()).isEqualTo(500);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.GENERIC_ERROR).doesNotContain("secret");
        assertThat(body.errors()).isEmpty();
    }

    @Test
    void neverLeaksSqlOnIntegrityViolations() {
        ErrorResponse body = factory.create(
                new DataIntegrityViolationException("Unique index UK_PRODUCTS_CODE; SQL [INSERT ...]"), "POST", "/x");

        assertThat(body.status()).isEqualTo(409);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.DATA_CONFLICT).doesNotContain("SQL");
    }

    @Test
    void sanitizesPathAgainstLogInjection() {
        assertThat(ErrorResponseFactory.sanitize("/a\r\nFAKE LOG LINE")).isEqualTo("/a__FAKE LOG LINE");
        assertThat(ErrorResponseFactory.sanitize("x".repeat(500))).hasSize(200);
        assertThat(ErrorResponseFactory.sanitize(null)).isEmpty();
    }
}
