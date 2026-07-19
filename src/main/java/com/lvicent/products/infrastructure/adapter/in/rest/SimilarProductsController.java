package com.lvicent.products.infrastructure.adapter.in.rest;

import com.lvicent.products.domain.model.ProductDetail;
import com.lvicent.products.domain.port.in.GetSimilarProductsUseCase;
import com.lvicent.products.infrastructure.adapter.in.rest.api.ProductApi;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
public class SimilarProductsController implements ProductApi {

    private final GetSimilarProductsUseCase getSimilarProducts;

    public SimilarProductsController(GetSimilarProductsUseCase getSimilarProducts) {
        this.getSimilarProducts = getSimilarProducts;
    }

    @Override
    public Mono<ResponseEntity<Flux<com.lvicent.products.infrastructure.adapter.in.rest.dto.ProductDetail>>> getProductSimilar(
            String productId, ServerWebExchange exchange) {
        return getSimilarProducts.getSimilarProducts(productId)
                .map(SimilarProductsController::toDto)
                .collectList()
                .map(details -> ResponseEntity.ok(Flux.fromIterable(details)));
    }

    private static com.lvicent.products.infrastructure.adapter.in.rest.dto.ProductDetail toDto(ProductDetail product) {
        return new com.lvicent.products.infrastructure.adapter.in.rest.dto.ProductDetail(
                product.id(), product.name(), product.price(), product.availability());
    }
}
