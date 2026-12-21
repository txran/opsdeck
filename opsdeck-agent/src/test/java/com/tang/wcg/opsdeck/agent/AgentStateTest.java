package com.tang.wcg.opsdeck.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 令牌写盘失败时，内存里的令牌不能先改：否则平台库还是旧令牌，Agent 却只认新的，
 * 之后所有调用都会 401，只能重启或上机改文件。
 */
class AgentStateTest {

    @TempDir
    Path tempDir;

    @Test
    void savesAndLoadsState() throws Exception {
        Path file = tempDir.resolve("agent.state");
        AgentState state = new AgentState();
        state.update("agent-1", "token-1");

        state.save(file);

        AgentState loaded = AgentState.load(file);
        assertEquals("agent-1", loaded.agentId());
        assertEquals("token-1", loaded.token());
    }

    @Test
    void replaceTokenRollsBackMemoryWhenSaveFails() throws Exception {
        Path blocker = tempDir.resolve("blocker");
        Files.writeString(blocker, "not a directory");
        Path brokenStateFile = blocker.resolve("agent.state");

        AgentState state = new AgentState();
        state.update("agent-1", "old-token");

        assertFalse(state.replaceToken(brokenStateFile, "new-token"));
        assertEquals("old-token", state.token(), "写盘失败后内存令牌必须回滚");
    }

    @Test
    void replaceTokenPersistsNewToken() throws Exception {
        Path file = tempDir.resolve("agent.state");
        AgentState state = new AgentState();
        state.update("agent-1", "old-token");

        assertTrue(state.replaceToken(file, "new-token"));
        assertEquals("new-token", AgentState.load(file).token());
    }
}