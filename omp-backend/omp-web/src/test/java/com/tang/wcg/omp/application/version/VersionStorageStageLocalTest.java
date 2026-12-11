package com.tang.wcg.omp.application.version;

import com.tang.wcg.omp.common.work.WorkDirs;
import com.tang.wcg.omp.server.channel.RemoteChannelFactory;
import com.tang.wcg.omp.server.manage.ServerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.any;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 上传先落 .work/tmp，数据库插入成功后才 promote 到 .work/storage。
 */
class VersionStorageStageLocalTest {

    @TempDir
    Path tempDir;

    @Test
    void stagesOutsideStorageThenPromotesToFinalPath() throws Exception {
        Path tmp = tempDir.resolve("tmp");
        Path storageDir = tempDir.resolve("storage");
        Files.createDirectories(tmp);
        Files.createDirectories(storageDir);

        WorkDirs workDirs = mock(WorkDirs.class);
        when(workDirs.getTmpDir()).thenReturn(tmp);
        when(workDirs.getStorageDir()).thenReturn(storageDir);
        ServerService serverService = mock(ServerService.class);
        when(serverService.findRepoServer(any(), any())).thenReturn(null);

        VersionStorage storage = new VersionStorage(workDirs, serverService, mock(RemoteChannelFactory.class));
        MockMultipartFile file = new MockMultipartFile("file", "demo.jar",
                "application/java-archive", "hello".getBytes(StandardCharsets.UTF_8));

        VersionStorage.StagedFile staged = storage.stage(file, 1L, 1L);
        Path finalFile = storageDir.resolve("demo/demo-1.0.0-1.jar");

        assertTrue(Files.isRegularFile(Path.of(staged.tempPath())));
        assertFalse(Files.exists(finalFile), "插库前不能出现在正式目录");

        storage.promote(staged, "demo/demo-1.0.0-1.jar");

        assertTrue(Files.isRegularFile(finalFile));
        assertFalse(Files.exists(Path.of(staged.tempPath())), "promote 后临时文件应被移走");
    }
}