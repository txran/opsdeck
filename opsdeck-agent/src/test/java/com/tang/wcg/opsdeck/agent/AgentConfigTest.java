package com.tang.wcg.opsdeck.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AgentConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void loads_new_opsdeck_properties() throws Exception {
        Path file = writeProperties("""
                opsdeck.agent.server=http://127.0.0.1:8080/
                opsdeck.agent.code=NEWCODE
                opsdeck.agent.port=9782
                opsdeck.agent.workDir=%s
                """.formatted(tempDir.resolve("new-work")));

        AgentConfig config = AgentConfig.load(file);

        assertEquals("http://127.0.0.1:8080", config.server());
        assertEquals("NEWCODE", config.code());
        assertEquals(9782, config.port());
    }

    private Path writeProperties(String content) throws Exception {
        Path file = tempDir.resolve("agent.properties");
        Files.writeString(file, content);
        return file;
    }
}
