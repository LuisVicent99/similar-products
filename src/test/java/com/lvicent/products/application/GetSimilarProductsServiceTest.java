package com.lvicent.products.application;

import com.lvicent.products.domain.exception.InvalidProductIdException;
import com.lvicent.products.domain.exception.ProductNotFoundException;
import com.lvicent.products.domain.model.ProductDetail;
import com.lvicent.products.domain.port.out.ProductDetailPort;
import com.lvicent.products.domain.port.out.SimilarProductIdsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetSimilarProductsServiceTest {

    private static final ProductDetail DRESS = new ProductDetail("2", "Dress", new BigDecimal("19.99"), true);
    private static final ProductDetail BLAZER = new ProductDetail("3", "Blazer", new BigDecimal("29.99"), false);
    private static final ProductDetail BOOTS = new ProductDetail("4", "Boots", new BigDecimal("39.99"), true);

    @Mock
    private SimilarProductIdsPort similarProductIdsPort;

    @Mock
    private ProductDetailPort productDetailPort;

    private GetSimilarProductsService service;

    @BeforeEach
    void setUp() {
        service = new GetSimilarProductsService(similarProductIdsPort, productDetailPort, 8);
    }

    @Test
    @DisplayName("returns the detail of every similar product preserving the similarity order")
    void returnsSimilarProductDetailsInSimilarityOrder() {
        when(similarProductIdsPort.findSimilarProductIds("1")).thenReturn(Flux.just("2", "3", "4"));
        when(productDetailPort.findProductDetail("2")).thenReturn(Mono.just(DRESS).delayElement(Duration.ofMillis(100)));
        when(productDetailPort.findProductDetail("3")).thenReturn(Mono.just(BLAZER));
        when(productDetailPort.findProductDetail("4")).thenReturn(Mono.just(BOOTS));

        StepVerifier.create(service.getSimilarProducts("1"))
                .expectNext(DRESS, BLAZER, BOOTS)
                .verifyComplete();
    }

    @Test
    @DisplayName("propagates ProductNotFoundException when the requested product does not exist")
    void propagatesNotFoundWhenRequestedProductDoesNotExist() {
        when(similarProductIdsPort.findSimilarProductIds("99")).thenReturn(Flux.error(new ProductNotFoundException("99")));

        StepVerifier.create(service.getSimilarProducts("99"))
                .verifyError(ProductNotFoundException.class);

        verifyNoInteractions(productDetailPort);
    }

    @Test
    @DisplayName("omits a similar product whose detail does not exist (404) and returns the rest")
    void omitsSimilarProductWhoseDetailIsNotFound() {
        when(similarProductIdsPort.findSimilarProductIds("1")).thenReturn(Flux.just("2", "3", "4"));
        when(productDetailPort.findProductDetail("2")).thenReturn(Mono.just(DRESS));
        when(productDetailPort.findProductDetail("3")).thenReturn(Mono.error(new ProductNotFoundException("3")));
        when(productDetailPort.findProductDetail("4")).thenReturn(Mono.just(BOOTS));

        StepVerifier.create(service.getSimilarProducts("1"))
                .expectNext(DRESS, BOOTS)
                .verifyComplete();
    }

    @Test
    @DisplayName("omits a similar product whose detail times out, answering within the time budget")
    void omitsSimilarProductWhoseDetailTimesOut() {
        when(similarProductIdsPort.findSimilarProductIds("1")).thenReturn(Flux.just("2", "3", "4"));
        when(productDetailPort.findProductDetail("2")).thenReturn(Mono.just(DRESS));
        when(productDetailPort.findProductDetail("3")).thenReturn(Mono.error(new TimeoutException("detail call timed out")));
        when(productDetailPort.findProductDetail("4")).thenReturn(Mono.just(BOOTS));

        StepVerifier.create(service.getSimilarProducts("1"))
                .expectNext(DRESS, BOOTS)
                .expectComplete()
                .verify(Duration.ofMillis(500));
    }

    @Test
    @DisplayName("omits a similar product whose detail fails with a server error")
    void omitsSimilarProductWhoseDetailFailsWithServerError() {
        when(similarProductIdsPort.findSimilarProductIds("1")).thenReturn(Flux.just("2", "3", "4"));
        when(productDetailPort.findProductDetail("2")).thenReturn(Mono.just(DRESS));
        when(productDetailPort.findProductDetail("3")).thenReturn(Mono.error(new IllegalStateException("upstream returned 500")));
        when(productDetailPort.findProductDetail("4")).thenReturn(Mono.just(BOOTS));

        StepVerifier.create(service.getSimilarProducts("1"))
                .expectNext(DRESS, BOOTS)
                .verifyComplete();
    }

    @Test
    @DisplayName("returns an empty result when the product has no similar products")
    void returnsEmptyWhenThereAreNoSimilarProducts() {
        when(similarProductIdsPort.findSimilarProductIds("1")).thenReturn(Flux.empty());

        StepVerifier.create(service.getSimilarProducts("1"))
                .verifyComplete();

        verifyNoInteractions(productDetailPort);
    }

    @Test
    @DisplayName("rejects a blank product id with InvalidProductIdException")
    void rejectsBlankProductId() {
        StepVerifier.create(service.getSimilarProducts(" "))
                .verifyError(InvalidProductIdException.class);

        verifyNoInteractions(similarProductIdsPort, productDetailPort);
    }
}
