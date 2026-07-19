package com.lvicent.products.application;

import com.lvicent.products.domain.exception.InvalidProductIdException;
import com.lvicent.products.domain.model.ProductDetail;
import com.lvicent.products.domain.port.in.GetSimilarProductsUseCase;
import com.lvicent.products.domain.port.out.ProductDetailPort;
import com.lvicent.products.domain.port.out.SimilarProductIdsPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public class GetSimilarProductsService implements GetSimilarProductsUseCase {

    private final SimilarProductIdsPort similarProductIdsPort;
    private final ProductDetailPort productDetailPort;
    private final int detailConcurrency;

    public GetSimilarProductsService(SimilarProductIdsPort similarProductIdsPort,
                                     ProductDetailPort productDetailPort,
                                     int detailConcurrency) {
        this.similarProductIdsPort = similarProductIdsPort;
        this.productDetailPort = productDetailPort;
        this.detailConcurrency = detailConcurrency;
    }

    @Override
    public Flux<ProductDetail> getSimilarProducts(String productId) {
        if (productId == null || productId.isBlank()) {
            return Flux.error(new InvalidProductIdException());
        }
        return similarProductIdsPort.findSimilarProductIds(productId)
                .flatMapSequential(this::findDetailOrSkip, detailConcurrency);
    }

    private Mono<ProductDetail> findDetailOrSkip(String similarId) {
        return productDetailPort.findProductDetail(similarId)
                .onErrorResume(_ -> Mono.empty());
    }
}
