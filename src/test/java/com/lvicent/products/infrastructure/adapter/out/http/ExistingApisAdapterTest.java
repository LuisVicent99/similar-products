package com.lvicent.products.infrastructure.adapter.out.http;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.lvicent.products.domain.exception.ProductNotFoundException;
import com.lvicent.products.domain.model.ProductDetail;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import io.netty.channel.ChannelOption;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.netty.http.client.HttpClient;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class ExistingApisAdapterTest {

    private static WireMockServer wireMock;

    private ExistingApisAdapter adapter;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMock.start();
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @BeforeEach
    void setUp() {
        wireMock.resetAll();
        adapter = newAdapter(circuitBreakerConfig(20));
    }

    @Test
    @DisplayName("maps the upstream product detail response to the domain model")
    void mapsProductDetailResponse() {
        wireMock.stubFor(get(urlEqualTo("/product/42"))
                .willReturn(okJson("{\"id\":\"42\",\"name\":\"Shirt\",\"price\":9.99,\"availability\":true}")));

        StepVerifier.create(adapter.findProductDetail("42"))
                .expectNext(new ProductDetail("42", "Shirt", new BigDecimal("9.99"), true))
                .verifyComplete();
    }

    @Test
    @DisplayName("maps the upstream similar ids response preserving order, even with numeric ids")
    void mapsSimilarIdsResponsePreservingOrder() {
        wireMock.stubFor(get(urlEqualTo("/product/1/similarids")).willReturn(okJson("[2,3,4]")));

        StepVerifier.create(adapter.findSimilarProductIds("1"))
                .expectNext("2", "3", "4")
                .verifyComplete();
    }

    @Test
    @DisplayName("propagates ProductNotFoundException when the similar ids call answers 404")
    void propagatesNotFoundFromSimilarIdsCall() {
        wireMock.stubFor(get(urlEqualTo("/product/99/similarids")).willReturn(aResponse().withStatus(404)));

        StepVerifier.create(adapter.findSimilarProductIds("99"))
                .verifyError(ProductNotFoundException.class);

        wireMock.verify(1, getRequestedFor(urlEqualTo("/product/99/similarids")));
    }

    @Test
    @DisplayName("propagates ProductNotFoundException on a 404 detail without retrying")
    void doesNotRetryNotFoundDetail() {
        wireMock.stubFor(get(urlEqualTo("/product/99")).willReturn(aResponse().withStatus(404)));

        StepVerifier.create(adapter.findProductDetail("99"))
                .verifyError(ProductNotFoundException.class);

        wireMock.verify(1, getRequestedFor(urlEqualTo("/product/99")));
    }

    @Test
    @DisplayName("retries once on a 5xx detail response and succeeds on the second attempt")
    void retriesOnceOnServerError() {
        wireMock.stubFor(get(urlEqualTo("/product/7")).inScenario("retry")
                .whenScenarioStateIs(STARTED)
                .willReturn(serverError())
                .willSetStateTo("recovered"));
        wireMock.stubFor(get(urlEqualTo("/product/7")).inScenario("retry")
                .whenScenarioStateIs("recovered")
                .willReturn(okJson("{\"id\":\"7\",\"name\":\"Boots\",\"price\":39.99,\"availability\":true}")));

        StepVerifier.create(adapter.findProductDetail("7"))
                .expectNext(new ProductDetail("7", "Boots", new BigDecimal("39.99"), true))
                .verifyComplete();

        wireMock.verify(2, getRequestedFor(urlEqualTo("/product/7")));
    }

    @Test
    @DisplayName("fails with a timeout on a slow detail response without retrying")
    void timesOutOnSlowDetailWithoutRetrying() {
        wireMock.stubFor(get(urlEqualTo("/product/8"))
                .willReturn(okJson("{\"id\":\"8\",\"name\":\"Coat\",\"price\":89.99,\"availability\":true}")
                        .withFixedDelay(1500)));

        StepVerifier.create(adapter.findProductDetail("8"))
                .verifyErrorSatisfies(ex -> assertThat(ex).isInstanceOf(TimeoutException.class));

        wireMock.verify(1, getRequestedFor(urlEqualTo("/product/8")));
    }

    @Test
    @DisplayName("opens the circuit after repeated failures and stops calling the upstream")
    void opensCircuitAfterRepeatedFailures() {
        adapter = newAdapter(circuitBreakerConfig(4));
        wireMock.stubFor(get(urlMatching("/product/50[0-9]")).willReturn(serverError()));

        StepVerifier.create(adapter.findProductDetail("501")).verifyError(UpstreamServerException.class);
        StepVerifier.create(adapter.findProductDetail("502")).verifyError(UpstreamServerException.class);

        StepVerifier.create(adapter.findProductDetail("503")).verifyError(CallNotPermittedException.class);

        wireMock.verify(4, getRequestedFor(urlMatching("/product/50[0-9]")));
    }

    @Test
    @DisplayName("serves the product detail from the cache on the second call")
    void cachesProductDetail() {
        wireMock.stubFor(get(urlEqualTo("/product/42"))
                .willReturn(okJson("{\"id\":\"42\",\"name\":\"Shirt\",\"price\":9.99,\"availability\":true}")));

        StepVerifier.create(adapter.findProductDetail("42")).expectNextCount(1).verifyComplete();
        StepVerifier.create(adapter.findProductDetail("42")).expectNextCount(1).verifyComplete();

        wireMock.verify(1, getRequestedFor(urlEqualTo("/product/42")));
    }

    @Test
    @DisplayName("serves the similar ids from the cache on the second call")
    void cachesSimilarIds() {
        wireMock.stubFor(get(urlEqualTo("/product/1/similarids")).willReturn(okJson("[2,3]")));

        StepVerifier.create(adapter.findSimilarProductIds("1")).expectNextCount(2).verifyComplete();
        StepVerifier.create(adapter.findSimilarProductIds("1")).expectNextCount(2).verifyComplete();

        wireMock.verify(1, getRequestedFor(urlEqualTo("/product/1/similarids")));
    }

    @Test
    @DisplayName("does not cache failures: a product that failed is fetched again")
    void doesNotCacheFailures() {
        wireMock.stubFor(get(urlEqualTo("/product/9")).inScenario("recovery")
                .whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(404))
                .willSetStateTo("recovered"));
        wireMock.stubFor(get(urlEqualTo("/product/9")).inScenario("recovery")
                .whenScenarioStateIs("recovered")
                .willReturn(okJson("{\"id\":\"9\",\"name\":\"Hat\",\"price\":5.99,\"availability\":true}")));

        StepVerifier.create(adapter.findProductDetail("9")).verifyError(ProductNotFoundException.class);

        await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                StepVerifier.create(adapter.findProductDetail("9"))
                        .expectNext(new ProductDetail("9", "Hat", new BigDecimal("5.99"), true))
                        .verifyComplete());

        wireMock.verify(2, getRequestedFor(urlEqualTo("/product/9")));
    }

    private static ExistingApisAdapter newAdapter(CircuitBreakerConfig circuitBreakerConfig) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 500)
                .responseTimeout(Duration.ofSeconds(1));
        WebClient webClient = WebClient.builder()
                .baseUrl(wireMock.baseUrl())
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(50))
                .retryExceptions(UpstreamServerException.class, WebClientRequestException.class)
                .ignoreExceptions(ProductNotFoundException.class)
                .build();

        TimeLimiterConfig timeLimiterConfig = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofMillis(500))
                .cancelRunningFuture(true)
                .build();

        return new ExistingApisAdapter(
                webClient,
                Caffeine.newBuilder().expireAfterWrite(Duration.ofSeconds(30)).maximumSize(10_000).buildAsync(),
                Caffeine.newBuilder().expireAfterWrite(Duration.ofSeconds(30)).maximumSize(10_000).buildAsync(),
                CircuitBreakerRegistry.of(circuitBreakerConfig),
                TimeLimiterRegistry.of(timeLimiterConfig),
                RetryRegistry.of(retryConfig));
    }

    private static CircuitBreakerConfig circuitBreakerConfig(int windowSize) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(windowSize)
                .minimumNumberOfCalls(windowSize)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .ignoreExceptions(ProductNotFoundException.class)
                .build();
    }
}
