package com.lvicent.products.domain.port.out;

import reactor.core.publisher.Flux;

public interface SimilarProductIdsPort {
    Flux<String> findSimilarProductIds(String productId);
}
