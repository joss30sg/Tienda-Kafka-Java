package com.microservice.quote.infrastructure.web;

import com.microservice.quote.application.dto.QuoteCommand;
import com.microservice.quote.application.port.in.CreateQuoteUseCase;
import com.microservice.quote.application.port.in.GetQuoteUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.security.Principal;

@RestController
@RequestMapping(QuoteController.BASE_PATH)
@Tag(name = "Cotizaciones")
@SecurityRequirement(name = "bearer")
public class QuoteController {

    public static final String BASE_PATH = "/api/v1/quotes";

    private final CreateQuoteUseCase createQuote;
    private final GetQuoteUseCase getQuote;

    public QuoteController(CreateQuoteUseCase createQuote, GetQuoteUseCase getQuote) {
        this.createQuote = createQuote;
        this.getQuote = getQuote;
    }

    @PostMapping
    @Operation(summary = "Cotiza la compra de un producto del catálogo según la cantidad y el tipo de cliente")
    public Mono<ResponseEntity<QuoteResponse>> create(@Valid @RequestBody QuoteRequest request, Principal principal) {
        return createQuote.execute(new QuoteCommand(request.productCode(), request.quantity(), request.customerType(),
                        principal.getName()))
                .map(QuoteResponse::from)
                .map(quote -> ResponseEntity.created(URI.create(BASE_PATH + "/" + quote.id())).body(quote));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtiene una cotización por su id")
    public Mono<QuoteResponse> get(@PathVariable String id) {
        return getQuote.execute(id).map(QuoteResponse::from);
    }
}
