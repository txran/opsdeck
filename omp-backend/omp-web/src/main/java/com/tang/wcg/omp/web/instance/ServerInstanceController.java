package com.tang.wcg.omp.web.instance;

import com.tang.wcg.omp.application.instance.AppInstanceVO;
import com.tang.wcg.omp.application.instance.InstanceService;
import com.tang.wcg.omp.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 服务器详情页的「部署视图」（技术设计 8.2 GET /api/servers/{id}/instances）。
 * <p>
 * 路径挂在 /api/servers 下，数据来自服务管理模块的实例：接口按 URL 归属放这里，
 * 业务模块不因路径前缀而反向依赖服务器模块。
 */
@RestController
@RequestMapping("/api/servers/{serverId}/instances")
@RequiredArgsConstructor
public class ServerInstanceController {

    private final InstanceService instanceService;

    @GetMapping
    public Result<List<AppInstanceVO>> list(@PathVariable Long serverId) {
        return Result.ok(instanceService.listByServer(serverId));
    }
}
