package com.tang.wcg.opsdeck.application.instance;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.server.manage.ServerDeleteChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 删除服务器前的占用检查（PRD FR-03、EX-15）：存在「运行中」或「部署中」实例的服务器禁止删除。
 * 注册为 Bean 后由 ServerService 遍历调用，服务模块因此不需要反向依赖。
 */
@Component
@RequiredArgsConstructor
public class AppInstanceServerDeleteChecker implements ServerDeleteChecker {

    private static final int MAX_NAMES = 5;

    private final AppInstanceMapper instanceMapper;

    @Override
    public Optional<String> blockReason(Long serverId) {
        List<AppInstance> blocking = instanceMapper.selectList(
                Wrappers.<AppInstance>lambdaQuery()
                        .eq(AppInstance::getServerId, serverId)
                        .in(AppInstance::getInstStatus,
                                AppInstance.InstanceStatus.DEPLOYING,
                                AppInstance.InstanceStatus.STARTING,
                                AppInstance.InstanceStatus.RUNNING,
                                AppInstance.InstanceStatus.STOPPING));
        if (blocking.isEmpty()) {
            return Optional.empty();
        }
        String ports = blocking.stream()
                .limit(MAX_NAMES)
                .map(i -> i.getPort().toString())
                .collect(Collectors.joining(", "));
        String more = blocking.size() > MAX_NAMES ? " 等" : "";
        return Optional.of("该服务器上还有 " + blocking.size() + " 个运行中或部署中的实例（端口 " + ports + more
                + "），请先停止或卸载后再删除");
    }
}
