package com.tang.wcg.opsdeck.system.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveDataMaskerTest {

    private final SensitiveDataMasker masker = new SensitiveDataMasker();

    @Test
    void masks_passwords_and_tokens_in_json() {
        String out = masker.mask("{\"username\":\"a\",\"password\":\"x\",\"passwordCipher\":\"c\",\"agentToken\":\"t\"}");

        assertTrue(out.contains("\"password\":\"***\""), out);
        assertTrue(out.contains("\"passwordCipher\":\"***\""), out);
        assertTrue(out.contains("\"agentToken\":\"***\""), out);
        assertTrue(out.contains("\"username\":\"a\""), out);
    }

    @Test
    void masks_query_string_credentials() {
        String out = masker.maskQuery("username=a&password=x&token=t");

        assertTrue(out.contains("password=***"), out);
        assertTrue(out.contains("token=***"), out);
        assertTrue(out.contains("username=a"), out);
    }

    @Test
    void masks_pre_auth_token() {
        String out = masker.mask("{\"preAuthToken\":\"secret-token\"}");

        assertTrue(out.contains("\"preAuthToken\":\"***\""), out);
    }
}