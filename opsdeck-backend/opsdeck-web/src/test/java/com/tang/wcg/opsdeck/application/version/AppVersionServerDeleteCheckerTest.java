package com.tang.wcg.opsdeck.application.version;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppVersionServerDeleteCheckerTest {

    @Test
    void blocksDeletingRepoServerThatStillStoresVersions() {
        AppVersionMapper mapper = mock(AppVersionMapper.class);
        when(mapper.countByStorageServerIncludingDeleted(7L)).thenReturn(2L);

        Optional<String> reason = new AppVersionServerDeleteChecker(mapper).blockReason(7L);

        assertTrue(reason.isPresent());
        assertTrue(reason.get().contains("2"));
        verify(mapper).countByStorageServerIncludingDeleted(7L);
        verify(mapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    void allowsDeletingServerWithoutStoredVersions() {
        AppVersionMapper mapper = mock(AppVersionMapper.class);
        when(mapper.countByStorageServerIncludingDeleted(7L)).thenReturn(0L);

        assertEquals(Optional.empty(), new AppVersionServerDeleteChecker(mapper).blockReason(7L));
    }
}
