package com.kheloyaar.battle.game;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"battle.start-seconds=1","battle.reveal-seconds=1","battle.transition-seconds=1","logging.level.root=WARN","debug=false"})
@EnabledIfEnvironmentVariable(named="TEST_DATABASE_URL",matches=".+")
class LocalPostgresIntegrationTest extends PostgresChecks {
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry){
        registry.add("spring.datasource.url",()->System.getenv("TEST_DATABASE_URL"));
        registry.add("spring.datasource.username",()->System.getenv().getOrDefault("TEST_DATABASE_USER","battle_test"));
        registry.add("spring.datasource.password",()->System.getenv().getOrDefault("TEST_DATABASE_PASSWORD",""));
    }
}
