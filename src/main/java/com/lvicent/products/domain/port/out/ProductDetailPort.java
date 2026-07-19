package com.lvicent.products.domain.port.out;

import com.lvicent.products.domain.model.ProductDetail;
import reactor.core.publisher.Mono;

public interface ProductDetailPort {
    Mono<ProductDetail> findProductDetail(String productId);
}
