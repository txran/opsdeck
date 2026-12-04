package com.tang.wcg.omp.application.version;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.server.manage.ServerDeleteChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 版本库服务器删除前置校验：还有版本文件存放在该机时禁止删除。
 * <p>
 * 服务器是逻辑删除，但版本记录仍指向 storage_server_id；删掉后回滚与下载都找不到文件，
 * 且平台无法再通过 SFTP 清理这些文件，所以必须先清理/切换版本库。
 */
@Component
@RequiredArgsConstructor
public class AppVersionServerDeleteChecker implements ServerDeleteChecker {

    private final AppVersionMapper versionMapper;

    @Override
    public Optional<String> blockReason(Long serverId) {
        Long count = versionMapper.selectCount(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getStorageServerId, serverId));
        if (count != null && count > 0) {
            return Optional.of("该服务器是版本库，仍有 " + count
                    + " 个版本文件存放在这里；请先清理这些文件并切换版本库后再删除服务器");
        }
        return Optional.empty();
    }
}
