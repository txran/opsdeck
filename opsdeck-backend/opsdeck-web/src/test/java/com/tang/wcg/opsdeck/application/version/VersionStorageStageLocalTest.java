package com.tang.wcg.opsdeck.application.version;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.work.WorkDirs;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.ServerService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 上传必须落在当前环境在线的 REPO 服务器；未配置时返回明确错误，不回退本机存储，
 * 避免同一服务的历史版本散落在不同位置导致回滚找不到文件。
 */
class VersionStorageStageLocalTest {

    @Test
    void rejects_upload_when_no_online_repo_server() {
        ServerService serverService = mock(ServerService.class);
        when(serverService.findRepoServer(any(), any())).thenReturn(null);

        VersionStorage storage = new VersionStorage(mock(WorkDirs.class), serverService, mock(RemoteChannelFactory.class));
        MockMultipartFile file = new MockMultipartFile("file", "demo.jar",
                "application/java-archive", "hello".getBytes(StandardCharsets.UTF_8));

        assertThrows(BizException.class, () -> storage.stage(file, 1L, 1L));
    }
}
