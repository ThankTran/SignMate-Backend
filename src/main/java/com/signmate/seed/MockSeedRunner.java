package com.signmate.seed;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("(local | dev | staging) & !prod")
@ConditionalOnProperty(name = "app.seed-mock-data", havingValue = "true")
public class MockSeedRunner implements ApplicationRunner {

    private final MockDataSeeder seeder;
    private final ConfigurableApplicationContext context;

    public MockSeedRunner(MockDataSeeder seeder, ConfigurableApplicationContext context) {
        this.seeder = seeder;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        // The transaction commits before the table totals are printed.
        var counts = seeder.seed();

        System.out.println("MOCK DATA READY — committed rows:");
        counts.forEach((table, count) -> System.out.printf("  %-22s %d%n", table, count));
        context.close();
    }
}
