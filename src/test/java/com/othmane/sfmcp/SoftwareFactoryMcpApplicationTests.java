package com.othmane.sfmcp;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.ai.anthropic.api-key=test-dummy",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" +
                "http://localhost:8180/realms/software-factory/protocol/openid-connect/certs"
})
class SoftwareFactoryMcpApplicationTests {

    @Test
    void contextLoads() {
    }

}
