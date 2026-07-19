package com.lvicent.products;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SimilarProductsApplication {
    static void main(String[] args) {
        SpringApplication.run(SimilarProductsApplication.class, args);
    }
}
