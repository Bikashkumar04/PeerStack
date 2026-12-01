package com.peerstack;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FoundationTest {
    @Autowired TestRestTemplate client;
    @Autowired JdbcTemplate jdbc;

    @Test
    void healthIncludesTheRealDatabase() {
        var response = client.getForEntity("/actuator/health", String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    @Test
    void flywayCreatesTheFreshSchemaAndPostgisIsAvailable() {
        assertThat(jdbc.queryForObject(
                "select count(*) from peerstack.flyway_schema_history where success", Integer.class)).isPositive();
        assertThat(jdbc.queryForObject("select public.postgis_version()", String.class)).isNotBlank();
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_schema='peerstack' and table_name='users'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void unimplementedEndpointIsProtected() {
        var response = client.getForEntity("/users", String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }
}
