package com.lvicent.products.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AppProperties(@DefaultValue ExistingApis existingApis,
                            @DefaultValue("8") int detailConcurrency,
                            @DefaultValue Http http,
                            @DefaultValue Cache cache) {

    public record ExistingApis(@DefaultValue("http://localhost:3001") String baseUrl) {
    }

    public record Http(@DefaultValue("1s") Duration connectTimeout,
                       @DefaultValue("2s") Duration responseTimeout) {
    }

    public record Cache(@DefaultValue("30s") Duration ttl,
                        @DefaultValue("10000") long maximumSize) {
    }
}
