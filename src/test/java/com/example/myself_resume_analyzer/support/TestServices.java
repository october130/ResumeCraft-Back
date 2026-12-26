package com.example.myself_resume_analyzer.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;

import java.util.UUID;

public final class TestServices {
    private TestServices() {}

    public static GenericContainer<?> redis() {
        return new GenericContainer<>("redis:7.4.2-alpine").withExposedPorts(6379).withReuse(false);
    }

    public static MySQLContainer<?> mysql() {
        return new MySQLContainer<>("mysql:8.0.40")
                .withDatabaseName("zhida_it_" + UUID.randomUUID().toString().replace("-", ""))
                .withUsername("zhida_it").withPassword(UUID.randomUUID().toString()).withReuse(false);
    }
}
