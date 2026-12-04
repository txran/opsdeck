package com.tang.wcg.omp.application.instance;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.application.AppErrorCode;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.server.jdk.ServerJdk;
import com.tang.wcg.omp.server.jdk.ServerJdkMapper;
import com.tang.wcg.omp.server.manage.Server;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 解析实例实际使用的 JDK 路径（PRD FR-04、EX-20、EX-21）。
 * <p>
 * 优先用实例自己的选择，其次用服务器的默认 JDK；两者都没有就拒绝。选择的路径必须在该服务器已扫描到的 JDK 里，
 * 避免填了任意路径后被拼进启动命令。
 */
@Component
@RequiredArgsConstructor
public class JdkResolver {

    private final ServerJdkMapper jdkMapper;

    public String resolve(Server server, String preferredPath) {
        if (preferredPath != null && !preferredPath.isBlank()) {
            Long exists = jdkMapper.selectCount(Wrappers.<ServerJdk>lambdaQuery()
                    .eq(ServerJdk::getServerId, server.getId())
                    .eq(ServerJdk::getJdkPath, preferredPath));
            if (exists == null || exists == 0) {
                throw BizException.paramError("该 JDK 路径未在服务器上扫描到：" + preferredPath + "，请重新扫描后再选");
            }
            return preferredPath;
        }
        if (server.getDefaultJdkId() != null) {
            ServerJdk jdk = jdkMapper.selectById(server.getDefaultJdkId());
            if (jdk != null) {
                return jdk.getJdkPath();
            }
        }
        throw new BizException(AppErrorCode.DEFAULT_JDK_MISSING,
                AppErrorCode.DEFAULT_JDK_MISSING.format(server.getServerName()));
    }
}
