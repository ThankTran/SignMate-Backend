package com.signmate.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

@Configuration
@Profile("prod")
public class ProductionEnvironment {

    @Bean
    static BeanFactoryPostProcessor requiredProductionEnvironment(Environment environment) {
        return (factory) -> {
            for (String key : java.util.List.of(
                "FIREBASE_PROJECT_ID",
                "CORS_ALLOWED_ORIGINS",
                "DATABASE_URL",
                "DATABASE_USERNAME",
                "DATABASE_PASSWORD"
            )) {
                String value = environment.getProperty(key);

                if (value == null || value.isBlank()) {
                    throw new IllegalStateException(
                        "Missing required production configuration: " + key
                    );
                }
            }
        };
    }
}
