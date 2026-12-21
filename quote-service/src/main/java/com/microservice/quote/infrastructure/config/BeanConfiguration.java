package com.microservice.quote.infrastructure.config;

import com.microservice.quote.application.port.in.ApplyProductChangeUseCase;
import com.microservice.quote.application.port.in.CreateQuoteUseCase;
import com.microservice.quote.application.port.in.GetQuoteUseCase;
import com.microservice.quote.application.port.in.ListCatalogUseCase;
import com.microservice.quote.application.usecase.ApplyProductChangeService;
import com.microservice.quote.application.usecase.CreateQuoteService;
import com.microservice.quote.application.usecase.GetQuoteService;
import com.microservice.quote.application.usecase.ListCatalogService;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import com.microservice.quote.domain.port.QuoteEventPublisher;
import com.microservice.quote.domain.port.QuoteRepositoryPort;
import io.micrometer.core.instrument.MeterRegistry;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;

import java.time.Clock;

/** Registra los casos de uso (la capa de aplicación no depende de Spring) y la documentación OpenAPI. */
@Configuration
public class BeanConfiguration {

    // En Prometheus queda como tienda_quotes_total (el sufijo "_created" está reservado por OpenMetrics)
    static final String QUOTES_METRIC = "tienda.quotes";

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public TransactionalOperator transactionalOperator(ReactiveTransactionManager transactionManager) {
        return TransactionalOperator.create(transactionManager);
    }

    @Bean
    public ApplyProductChangeUseCase applyProductChangeUseCase(CatalogRepositoryPort catalog) {
        return new ApplyProductChangeService(catalog);
    }

    /**
     * La cotización y su evento en el outbox se guardan en la misma transacción. Además se cuenta cada cotización
     * creada por tipo de cliente (métrica para Grafana), sin que el caso de uso dependa de Micrometer.
     */
    @Bean
    public CreateQuoteUseCase createQuoteUseCase(CatalogRepositoryPort catalog, QuoteRepositoryPort quotes,
                                                 QuoteEventPublisher events, Clock clock,
                                                 TransactionalOperator transaction, MeterRegistry meters) {
        CreateQuoteService service = new CreateQuoteService(catalog, quotes, events, clock);
        return command -> transaction.transactional(service.execute(command))
                .doOnNext(quote -> meters.counter(QUOTES_METRIC, "customer_type", quote.customerType().name())
                        .increment());
    }

    @Bean
    public GetQuoteUseCase getQuoteUseCase(QuoteRepositoryPort quotes) {
        return new GetQuoteService(quotes);
    }

    @Bean
    public ListCatalogUseCase listCatalogUseCase(CatalogRepositoryPort catalog) {
        return new ListCatalogService(catalog);
    }

    @Bean
    public OpenAPI quoteServiceOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Quote Service · Cotizaciones de compras").version("1.0.0")
                        .description("Cotiza productos del catálogo sincronizado por Kafka. "
                                + "Usa el token JWT que emite product-service (POST /api/v1/auth/token)."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
