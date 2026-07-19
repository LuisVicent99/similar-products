package com.lvicent.products.infrastructure.config;

import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.lvicent.products.domain.model.ProductDetail;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class CacheConfig {

    @Bean
    public AsyncCache<String, List<String>> similarIdsCache(AppProperties properties) {
        return newCache(properties);
    }

    @Bean
    public AsyncCache<String, ProductDetail> productDetailCache(AppProperties properties) {
        return newCache(properties);
    }

    private static <T> AsyncCache<String, T> newCache(AppProperties properties) {
        return Caffeine.newBuilder()
                .expireAfterWrite(properties.cache().ttl())
                .maximumSize(properties.cache().maximumSize())
                .buildAsync();
    }
}
