package com.tang.wcg.opsdeck.web.agent;

import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.server.agent.AgentAssetService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;

/**
 * Agent 安装包与安装脚本的分发（技术设计 8.3、7.12）。
 * <p>
 * 安装脚本与安装包不需要令牌：一行安装命令里没法带令牌。平台只在内网使用。
 */
@RestController
@RequestMapping("/api/agent/v1")
@RequiredArgsConstructor
public class AgentAssetController {

    private final AgentAssetService assetService;

    /** 安装脚本，直接用于 curl | sh */
    @GetMapping(value = "/install.sh", produces = "text/plain;charset=UTF-8")
    public String installScript() {
        return assetService.installScript();
    }

    /** 某个架构的安装包信息，页面展示版本与 MD5 */
    @GetMapping("/package")
    public Result<AgentAssetService.AgentPackage> packageInfo(@RequestParam String arch) {
        return Result.ok(assetService.find(arch).orElse(null));
    }

    /** 下载安装包 */
    @GetMapping("/package/download")
    public ResponseEntity<Resource> downloadPackage(@RequestParam String arch) {
        Path file = assetService.packageFile(arch);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.getFileName() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.toFile().length())
                .body(new FileSystemResource(file));
    }
}
