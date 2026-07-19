package com.lvicent.products.infrastructure.config;

import com.lvicent.products.application.GetSimilarProductsService;
import com.lvicent.products.domain.port.in.GetSimilarProductsUseCase;
import com.lvicent.products.domain.port.out.ProductDetailPort;
import com.lvicent.products.domain.port.out.SimilarProductIdsPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class UseCaseConfig {

    @Bean
    public GetSimilarProductsUseCase getSimilarProductsUseCase(SimilarProductIdsPort similarProductIdsPort,
                                                               ProductDetailPort productDetailPort,
                                                               AppProperties properties) {
        return new GetSimilarProductsService(similarProductIdsPort, productDetailPort, properties.detailConcurrency());
    }
}
