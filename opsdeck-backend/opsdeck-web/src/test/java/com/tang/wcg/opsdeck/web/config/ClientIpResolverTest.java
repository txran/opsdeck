package com.tang.wcg.opsdeck.web.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpResolverTest {

    @Test
    void trusts_forwarded_header_only_from_loopback_proxy() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "10.1.2.3, 127.0.0.1");

        assertEquals("10.1.2.3", ClientIpResolver.resolve(request));
    }

    @Test
    void ignores_spoofed_forwarded_header_from_remote_client() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.16.49.9");
        request.addHeader("X-Forwarded-For", "1.2.3.4");

        assertEquals("172.16.49.9", ClientIpResolver.resolve(request));
    }
}
