package edu.campusbite;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public class BaseDatosPruebas
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext contexto) {
        String url = "jdbc:h2:mem:spring_" + UUID.randomUUID()
                + ";MODE=PostgreSQL"
                + ";DATABASE_TO_LOWER=TRUE"
                + ";DB_CLOSE_DELAY=-1";

        TestPropertyValues.of(
                "spring.datasource.url=" + url,
                "spring.datasource.username=sa",
                "spring.datasource.password="
        ).applyTo(contexto);

        try {
            String esquema = Files.readString(
                    Path.of("db", "init", "01-schema.sql"),
                    StandardCharsets.UTF_8
            ).replace("TIMESTAMPTZ", "TIMESTAMP WITH TIME ZONE");

            ResourceDatabasePopulator inicializador =
                    new ResourceDatabasePopulator(
                            new ByteArrayResource(
                                    esquema.getBytes(StandardCharsets.UTF_8)
                            )
                    );

            inicializador.execute(
                    new DriverManagerDataSource(url, "sa", "")
            );
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "No se pudo leer el esquema de las pruebas", e
            );
        }
    }
}
