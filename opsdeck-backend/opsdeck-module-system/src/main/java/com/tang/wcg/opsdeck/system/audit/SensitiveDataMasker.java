package com.tang.wcg.opsdeck.system.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * 台账脱敏：JSON 递归替换敏感 key；非 JSON 用正则兜底，最后截断 4KB。
 */
@Slf4j
@Component
public class SensitiveDataMasker {

    private static final int MAX_LENGTH = 4096;
    private static final Set<String> SENSITIVE = Set.of(
            "password", "oldpassword", "newpassword", "passwordcipher",
            "oldpasswordcipher", "newpasswordcipher", "authsecret", "keypassphrase",
            "agenttoken", "preauthtoken", "token", "secret", "accesstoken", "refreshtoken");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String JSON_PATTERN =
            "(?i)(\"(?:password|oldPassword|newPassword|passwordCipher|oldPasswordCipher|newPasswordCipher|authSecret|keyPassphrase|agentToken|preAuthToken|token|secret|accessToken|refreshToken)\"\\s*:\\s*\")([^\"]*)(\")";
    private static final String QUERY_PATTERN =
            "(?i)(password|oldPassword|newPassword|passwordCipher|oldPasswordCipher|newPasswordCipher|authSecret|keyPassphrase|agentToken|preAuthToken|token|secret)=([^&]*)";

    public String mask(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String masked = text;
        try {
            JsonNode node = MAPPER.readTree(text);
            maskNode(node);
            masked = MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            masked = text.replaceAll(JSON_PATTERN, "$1***$3")
                    .replaceAll(QUERY_PATTERN, "$1=***");
        }
        return masked.length() <= MAX_LENGTH ? masked : masked.substring(0, MAX_LENGTH) + "...";
    }

    public String maskQuery(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        return query.replaceAll(QUERY_PATTERN, "$1=***");
    }

    private void maskNode(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            Iterator<String> names = object.fieldNames();
            while (names.hasNext()) {
                String name = names.next();
                if (isSensitive(name)) {
                    object.put(name, "***");
                } else {
                    maskNode(object.get(name));
                }
            }
        } else if (node.isArray()) {
            node.forEach(this::maskNode);
        }
    }

    private boolean isSensitive(String name) {
        return SENSITIVE.contains(name.toLowerCase(Locale.ROOT));
    }
}