package com.familyhub.demo.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.EntityType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Every table exists on the dev profile's H2 database, which the web app's browser tests
 * run on. Hibernate only logs a table it can't create there (a column named after a word H2
 * reserves, such as {@code year}), so without this the first sign is a browser test failing
 * on a screen that reads it.
 */
@DataJpaTest(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class DevDatabaseSchemaTest {

    @Autowired
    EntityManager em;

    @DynamicPropertySource
    static void devDatabase(DynamicPropertyRegistry registry) throws IOException {
        var dev = new YamlPropertySourceLoader()
                .load("dev", new ClassPathResource("application-dev.yml")).getFirst();
        registry.add("spring.datasource.url", () -> dev.getProperty("spring.datasource.url"));
        registry.add("spring.datasource.driver-class-name",
                () -> dev.getProperty("spring.datasource.driver-class-name"));
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
    }

    @Test
    void everyEntityHasItsTable() {
        var names = em.getMetamodel().getEntities().stream().map(EntityType::getName).sorted().toList();
        assertThat(names).contains("MovieAsk", "TrustedPhone");
        for (String name : names) {
            assertThatCode(() -> em.createQuery("select count(e) from " + name + " e").getSingleResult())
                    .as("table of %s", name)
                    .doesNotThrowAnyException();
        }
    }
}
