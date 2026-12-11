package com.tang.wcg.omp.application.version;

import com.tang.wcg.omp.common.work.WorkDirs;
import com.tang.wcg.omp.server.channel.ExecResult;
import com.tang.wcg.omp.server.channel.RemoteChannel;
import com.tang.wcg.omp.server.channel.RemoteChannelFactory;
import com.tang.wcg.omp.server.channel.RemoteCommand;
import com.tang.wcg.omp.server.manage.AccessType;
import com.tang.wcg.omp.server.manage.Server;
import com.tang.wcg.omp.server.manage.ServerService;
import com.tang.wcg.omp.application.app.App;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VersionStorageRepoDirTest {

    @Test
    void createsServiceDirectoryBeforeMovingJarOnRepo() throws Exception {
        Server repo = new Server();
        repo.setId(1L);
        repo.setAccessType(AccessType.SSH_PASSWORD);
        repo.setRepoRoot("/repo");

        ServerService serverService = mock(ServerService.class);
        when(serverService.findRepoServer(any(), any())).thenReturn(repo);
        when(serverService.getByIdOrThrow(1L)).thenReturn(repo);

        RemoteChannel channel = new RecordingChannel();
        RemoteChannelFactory channelFactory = mock(RemoteChannelFactory.class);
        when(channelFactory.open(repo)).thenReturn(channel);

        VersionStorage storage = new VersionStorage(mock(WorkDirs.class), serverService, channelFactory);

        App app = new App();
        app.setServiceCode("repo-e2e");
        app.setServiceName("版本库验收");
        MockMultipartFile file = new MockMultipartFile("file", "repo.jar",
                "application/java-archive", "R".getBytes(StandardCharsets.UTF_8));

        VersionStorage.StagedFile staged = storage.stage(file, 1L, 1L);
        storage.promote(staged, "repo-e2e/repo-e2e-1.2.0-1.jar");

        List<RemoteCommand> commands = ((RecordingChannel) channel).commands;
        int dirIndex = -1;
        int moveIndex = -1;
        for (int i = 0; i < commands.size(); i++) {
            if (commands.get(i) instanceof RemoteCommand.DirWriteTest test
                    && test.dir().equals("/repo/repo-e2e")) {
                dirIndex = i;
            }
            if (commands.get(i) instanceof RemoteCommand.MoveFile move
                    && move.to().equals("/repo/repo-e2e/repo-e2e-1.2.0-1.jar")) {
                moveIndex = i;
            }
        }
        assertTrue(dirIndex >= 0, "上传前必须创建服务目录，否则 mv 到不存在的目录会失败");
        assertTrue(moveIndex > dirIndex, "服务目录要在移动 jar 之前创建");
    }

    private static final class RecordingChannel implements RemoteChannel {

        private final List<RemoteCommand> commands = new ArrayList<>();

        @Override
        public void connect() {
        }

        @Override
        public ExecResult execute(RemoteCommand command) {
            commands.add(command);
            return new ExecResult(0, "OK", "", false);
        }

        @Override
        public com.tang.wcg.omp.server.metric.MetricSample metrics() {
            return null;
        }

        @Override
        public void upload(InputStream in, String remotePath) {
            // 只记录顺序，不真正落盘
        }

        @Override
        public InputStream download(String remotePath) {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public void close() {
        }
    }
}
