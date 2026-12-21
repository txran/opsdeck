package com.tang.wcg.opsdeck.web.service;

import com.tang.wcg.opsdeck.application.version.AppVersionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 文件被清理后下载必须先返回 4xx；不能先发 200，再让用户拿到 0 字节 jar。
 */
class VersionDownloadMissingFileTest {

    @Test
    void returnsNotFoundWhenFileWasCleaned() {
        AppVersionService versionService = mock(AppVersionService.class);
        when(versionService.exists(1L)).thenReturn(false);
        VersionController controller = new VersionController(versionService);

        ResponseEntity<?> response = controller.download(1L);

        assertEquals(404, response.getStatusCode().value());
    }
}