package com.lvicent.products.domain.port.in;

import com.lvicent.products.domain.model.ProductDetail;
import reactor.core.publisher.Flux;

public interface GetSimilarProductsUseCase {

    Flux<ProductDetail> getSimilarProducts(String productId);
}
