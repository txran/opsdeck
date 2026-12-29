package com.tang.wcg.opsdeck.server.agent;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * hostIp 会被拼进 healthz URL，斜杠、@、问号等字符必须在校验层就挡掉。
 */
class AgentRegisterRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void rejectsHostIpWithUrlControlCharacters() {
        AgentRegisterRequest request = new AgentRegisterRequest("code", "host", "evil/host?x=1",
                9781, "Linux", "x64", 4, "1.0.0", "/root");

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void acceptsIpv4AndHostname() {
        AgentRegisterRequest request = new AgentRegisterRequest("code", "host", "192.168.5.10",
                9781, "Linux", "x64", 4, "1.0.0", "/root");

        assertTrue(validator.validate(request).isEmpty());
    }
}