package com.tang.wcg.opsdeck.web.instance;

import com.tang.wcg.opsdeck.application.instance.AppInstanceVO;
import com.tang.wcg.opsdeck.application.instance.InstanceService;
import com.tang.wcg.opsdeck.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 部署视图：某台服务器上的实例（技术设计 8.2 /api/server/instanceList）。
 * 路径前缀落在 server 模块下，但数据属于实例域，所以类放在 web.instance。
 */
@RestController
@RequestMapping("/api/server")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('server:query')")
public class ServerInstanceController {

    private final InstanceService instanceService;

    @GetMapping("/instanceList")
    public Result<List<AppInstanceVO>> list(@RequestParam Long id) {
        return Result.ok(instanceService.listByServer(id));
    }
}
