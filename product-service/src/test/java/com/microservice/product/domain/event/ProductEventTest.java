package com.microservice.product.domain.event;

import com.microservice.product.domain.model.Category;
import com.microservice.product.domain.model.Product;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static com.microservice.product.ProductFixtures.NOW;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ProductEvent · versión que viaja en cada evento")
class ProductEventTest {

    @Test
    void aProductWithoutVersionTravelsWithVersionZero() {
        Product unsaved = Product.create("ele-01", "Audífonos", "Sonora", Category.ELECTRONICA, null,
                new BigDecimal("45.90"), 10, NOW);

        ProductEvent event = ProductEvent.created(unsaved, NOW);

        assertThat(event.version()).isZero();
        assertThat(event.type()).isEqualTo(ProductEventType.CREATED);
        assertThat(event.code()).isEqualTo("ELE-01");
    }

    @Test
    void aDeletionCountsAsOneMoreVersion() {
        ProductEvent event = ProductEvent.deleted(product(1L, "ELE-01", "Audífonos", 3L), NOW);

        assertThat(event.version()).isEqualTo(4L);
        assertThat(event.type()).isEqualTo(ProductEventType.DELETED);
    }
}
