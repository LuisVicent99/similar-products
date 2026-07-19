package com.lvicent.products.infrastructure.adapter.out.http;

import com.github.benmanes.caffeine.cache.AsyncCache;
import com.lvicent.products.domain.exception.ProductNotFoundException;
import com.lvicent.products.domain.model.ProductDetail;
import com.lvicent.products.domain.port.out.ProductDetailPort;
import com.lvicent.products.domain.port.out.SimilarProductIdsPort;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import io.github.resilience4j.reactor.retry.RetryOperator;
import io.github.resilience4j.reactor.timelimiter.TimeLimiterOperator;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.function.Function;

@Component
public class ExistingApisAdapter implements SimilarProductIdsPort, ProductDetailPort {

    public static final String DETAIL_CIRCUIT_BREAKER = "productDetail";
    public static final String DETAIL_TIME_LIMITER = "productDetail";
    public static final String RETRY = "existingApis";

    private static final Logger log = LoggerFactory.getLogger(ExistingApisAdapter.class);
    private static final ParameterizedTypeReference<List<String>> ID_LIST = new ParameterizedTypeReference<>() {
    };

    private final WebClient existingApisWebClient;
    private final AsyncCache<String, List<String>> similarIdsCache;
    private final AsyncCache<String, ProductDetail> productDetailCache;
    private final CircuitBreaker detailCircuitBreaker;
    private final TimeLimiter detailTimeLimiter;
    private final Retry retryCall;

    public ExistingApisAdapter(WebClient existingApisWebClient,
                               AsyncCache<String, List<String>> similarIdsCache,
                               AsyncCache<String, ProductDetail> productDetailCache,
                               CircuitBreakerRegistry circuitBreakerRegistry,
                               TimeLimiterRegistry timeLimiterRegistry,
                               RetryRegistry retryRegistry) {
        this.existingApisWebClient = existingApisWebClient;
        this.similarIdsCache = similarIdsCache;
        this.productDetailCache = productDetailCache;
        this.detailCircuitBreaker = circuitBreakerRegistry.circuitBreaker(DETAIL_CIRCUIT_BREAKER);
        this.detailTimeLimiter = timeLimiterRegistry.timeLimiter(DETAIL_TIME_LIMITER);
        this.retryCall = retryRegistry.retry(RETRY);
    }

    @Override
    public Flux<String> findSimilarProductIds(String productId) {
        return cached(similarIdsCache, productId, this::fetchSimilarProductIds)
                .flatMapMany(Flux::fromIterable);
    }

    @Override
    public Mono<ProductDetail> findProductDetail(String productId) {
        return cached(productDetailCache, productId, this::fetchProductDetail)
                .doOnError(ex -> log.warn("Detail of product {} could not be fetched: {}", productId, ex.toString()));
    }

    private Mono<List<String>> fetchSimilarProductIds(String productId) {
        return existingApisWebClient.get()
                .uri("/product/{productId}/similarids", productId)
                .retrieve()
                .onStatus(HttpStatus.NOT_FOUND::equals, response -> notFound(response, productId))
                .onStatus(HttpStatusCode::is5xxServerError, response -> upstreamError(response, "similarids", productId))
                .bodyToMono(ID_LIST)
                .transformDeferred(RetryOperator.of(retryCall));
    }

    private Mono<ProductDetail> fetchProductDetail(String productId) {
        return existingApisWebClient.get()
                .uri("/product/{productId}", productId)
                .retrieve()
                .onStatus(HttpStatus.NOT_FOUND::equals, response -> notFound(response, productId))
                .onStatus(HttpStatusCode::is5xxServerError, response -> upstreamError(response, "detail", productId))
                .bodyToMono(ProductDetail.class)
                .transformDeferred(TimeLimiterOperator.of(detailTimeLimiter))
                .transformDeferred(CircuitBreakerOperator.of(detailCircuitBreaker))
                .transformDeferred(RetryOperator.of(retryCall));
    }

    private static Mono<Throwable> notFound(ClientResponse response, String productId) {
        return response.releaseBody().then(Mono.error(new ProductNotFoundException(productId)));
    }

    private static Mono<Throwable> upstreamError(ClientResponse response, String call, String productId) {
        return response.releaseBody().then(Mono.error(new UpstreamServerException(
                "Upstream %s call for product %s failed with status %d".formatted(call, productId, response.statusCode().value()))));
    }

    private static <T> Mono<T> cached(AsyncCache<String, T> cache, String key, Function<String, Mono<T>> loader) {
        return Mono.defer(() -> Mono.fromFuture(
                cache.get(key, (id, _) -> loader.apply(id).toFuture()),
                true));
    }
}
