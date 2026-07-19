package com.lvicent.products;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

@Tag("e2e")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SimilarProductsE2EIT {

    private static WireMockServer wireMock;

    @LocalServerPort
    private int port;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMock.start();
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @DynamicPropertySource
    static void existingApisUrl(DynamicPropertyRegistry registry) {
        registry.add("app.existing-apis.base-url", () -> wireMock.baseUrl());
    }

    @BeforeEach
    void setUp() {
        wireMock.resetAll();
        RestAssured.port = port;
    }

    @Test
    @DisplayName("returns the similar products with full detail preserving the similarity order")
    void returnsSimilarProductsInOrder() {
        wireMock.stubFor(get(urlEqualTo("/product/1/similarids")).willReturn(okJson("[\"2\",\"3\",\"4\"]")));
        stubDetail("2", "Dress", "19.99", true);
        stubDetail("3", "Blazer", "29.99", false);
        stubDetail("4", "Boots", "39.99", true);

        RestAssured.get("/product/1/similar")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("id", contains("2", "3", "4"))
                .body("[0].name", equalTo("Dress"))
                .body("[0].price", equalTo(19.99f))
                .body("[0].availability", equalTo(true))
                .body("[1].availability", equalTo(false));
    }

    @Test
    @DisplayName("answers 404 with the error body when the requested product does not exist")
    void answers404ForUnknownRootProduct() {
        wireMock.stubFor(get(urlEqualTo("/product/999/similarids")).willReturn(aResponse().withStatus(404)));

        RestAssured.get("/product/999/similar")
                .then()
                .statusCode(404)
                .contentType(ContentType.JSON)
                .body("status", equalTo(404))
                .body("error", equalTo("Not Found"))
                .body("path", equalTo("/product/999/similar"))
                .body("timestamp", not(emptyString()))
                .body("message", not(emptyString()));
    }

    @Test
    @DisplayName("omits a similar product whose detail answers 404 and returns the rest")
    void omitsMissingSimilarProduct() {
        wireMock.stubFor(get(urlEqualTo("/product/10/similarids")).willReturn(okJson("[\"11\",\"12\",\"13\"]")));
        stubDetail("11", "Shirt", "9.99", true);
        wireMock.stubFor(get(urlEqualTo("/product/12")).willReturn(aResponse().withStatus(404)));
        stubDetail("13", "Jeans", "49.99", true);

        RestAssured.get("/product/10/similar")
                .then()
                .statusCode(200)
                .body("id", contains("11", "13"));
    }

    @Test
    @DisplayName("omits a similar product whose detail is slower than the timeout and returns the rest")
    void omitsSlowSimilarProduct() {
        wireMock.stubFor(get(urlEqualTo("/product/20/similarids")).willReturn(okJson("[\"21\",\"22\"]")));
        stubDetail("21", "Scarf", "7.99", true);
        wireMock.stubFor(get(urlEqualTo("/product/22"))
                .willReturn(okJson("{\"id\":\"22\",\"name\":\"Slow\",\"price\":1.0,\"availability\":true}")
                        .withFixedDelay(4000)));

        RestAssured.get("/product/20/similar")
                .then()
                .statusCode(200)
                .body("id", contains("21"));
    }

    @Test
    @DisplayName("omits a similar product whose detail keeps failing with 500 and returns the rest")
    void omitsFailingSimilarProduct() {
        wireMock.stubFor(get(urlEqualTo("/product/30/similarids")).willReturn(okJson("[\"31\",\"32\"]")));
        wireMock.stubFor(get(urlEqualTo("/product/31")).willReturn(serverError()));
        stubDetail("32", "Sneakers", "59.99", true);

        RestAssured.get("/product/30/similar")
                .then()
                .statusCode(200)
                .body("id", contains("32"));
    }

    @Test
    @DisplayName("returns an empty array with 200 when the product has no similar products")
    void returnsEmptyArrayWhenNoSimilars() {
        wireMock.stubFor(get(urlEqualTo("/product/40/similarids")).willReturn(okJson("[]")));

        RestAssured.get("/product/40/similar")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("$", hasSize(0));
    }

    private static void stubDetail(String id, String name, String price, boolean availability) {
        wireMock.stubFor(get(urlEqualTo("/product/" + id)).willReturn(okJson(
                "{\"id\":\"%s\",\"name\":\"%s\",\"price\":%s,\"availability\":%s}"
                        .formatted(id, name, price, availability))));
    }
}
