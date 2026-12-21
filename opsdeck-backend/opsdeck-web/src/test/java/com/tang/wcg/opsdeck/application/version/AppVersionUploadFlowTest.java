package com.tang.wcg.opsdeck.application.version;

import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 上传顺序：先落临时文件 → 锁服务行 → 查重/分配 build_no → 插库 → 成功后才挪到正式目录。
 * 这样插库失败不会留下正式目录里的孤儿文件，同一服务的并发上传也被串行化。
 */
class AppVersionUploadFlowTest {

    @Test
    void locksServiceBeforeDuplicateCheckAndPromotesOnlyAfterInsert() throws Exception {
        AppMapper appMapper = mock(AppMapper.class);
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        VersionStorage storage = mock(VersionStorage.class);
        App app = new App();
        app.setId(10L);
        app.setServiceCode("demo");
        when(appMapper.selectById(10L)).thenReturn(app);
        when(appMapper.lockById(10L)).thenReturn(10L);

        when(versionMapper.selectOne(any())).thenReturn(null);
        when(versionMapper.selectMaxBuildNo(10L, "1.0.0")).thenReturn(0);
        doAnswer(invocation -> {
            AppVersion row = invocation.getArgument(0);
            row.setId(100L);
            return 1;
        }).when(versionMapper).insert(any(AppVersion.class));

        VersionStorage.StagedFile staged = new VersionStorage.StagedFile("temp-1", null, 5L, "md5-1");
        when(storage.stage(any(), any(), any())).thenReturn(staged);

        AppVersionService service = new AppVersionService(appMapper, versionMapper,
                mock(AppInstanceMapper.class), storage, transactionTemplate(), mock(DataScopeService.class));

        MockMultipartFile file = new MockMultipartFile("file", "demo.jar",
                "application/java-archive", "hello".getBytes(StandardCharsets.UTF_8));
        Long id = service.upload(10L, file, "1.0.0", "first");

        assertEquals(100L, id);
        InOrder order = inOrder(appMapper, versionMapper, storage);
        order.verify(appMapper).lockById(10L);
        order.verify(versionMapper).selectOne(any());
        order.verify(versionMapper).insert(any(AppVersion.class));
        order.verify(storage).promote(staged, "demo/demo-1.0.0-1.jar");
    }

    @Test
    void discardsStagedFileWhenInsertFails() throws Exception {
        AppMapper appMapper = mock(AppMapper.class);
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        VersionStorage storage = mock(VersionStorage.class);
        App app = new App();
        app.setId(10L);
        app.setServiceCode("demo");
        when(appMapper.selectById(10L)).thenReturn(app);
        when(appMapper.lockById(10L)).thenReturn(10L);
        when(versionMapper.selectOne(any())).thenReturn(null);
        when(versionMapper.selectMaxBuildNo(10L, "1.0.0")).thenReturn(0);
        doThrow(new RuntimeException("db down")).when(versionMapper).insert(any(AppVersion.class));

        VersionStorage.StagedFile staged = new VersionStorage.StagedFile("temp-1", null, 5L, "md5-1");
        when(storage.stage(any(), any(), any())).thenReturn(staged);

        AppVersionService service = new AppVersionService(appMapper, versionMapper,
                mock(AppInstanceMapper.class), storage, transactionTemplate(), mock(DataScopeService.class));

        MockMultipartFile file = new MockMultipartFile("file", "demo.jar",
                "application/java-archive", "hello".getBytes(StandardCharsets.UTF_8));

        assertThrows(RuntimeException.class, () -> service.upload(10L, file, "1.0.0", null));
        verify(storage).discard(staged);
    }

    private static TransactionTemplate transactionTemplate() {
        TransactionTemplate template = mock(TransactionTemplate.class);
        when(template.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        return template;
    }
}