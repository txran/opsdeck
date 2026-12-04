package com.tang.wcg.omp.web.agent;

import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.server.agent.AgentAssetService;
import com.tang.wcg.omp.server.agent.AgentService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;

/**
 * Agent 安装包与安装脚本的分发（技术设计 8.3、7.12）。
 * <p>
 * 安装脚本与安装包不需要令牌：一行安装命令里没法带令牌。平台只在内网使用，这是可接受的取舍；
 * 下载 jar 需要 Agent 令牌，避免内网任何人拿到制品。
 */
@Slf4j
@RestController
@RequestMapping("/api/agent/v1")
@RequiredArgsConstructor
public class AgentAssetController {

    private final AgentAssetService assetService;
    private final AgentService agentService;

    /** 安装脚本，直接用于 curl | sh */
    @GetMapping(value = "/install.sh", produces = "text/plain;charset=UTF-8")
    public String installScript() {
        return assetService.installScript();
    }

    /** 某个架构的安装包信息，页面展示版本与 MD5 */
    @GetMapping("/packages/{arch}")
    public Result<AgentAssetService.AgentPackage> packageInfo(@PathVariable String arch) {
        return Result.ok(assetService.find(arch).orElse(null));
    }

    /** 下载安装包 */
    @GetMapping("/packages/{arch}/download")
    public ResponseEntity<Resource> downloadPackage(@PathVariable String arch) {
        Path file = assetService.packageFile(arch);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.getFileName() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.toFile().length())
                .body(new FileSystemResource(file));
    }

    /**
     * Agent 下载 jar。令牌必须属于请求者自己，避免内网互相下载制品。
     * 文件在 .work/tmp 下，由部署流程写入，传输完成后由平台删除。
     */
    @GetMapping("/files/{fileId}")
    public ResponseEntity<Resource> downloadFile(@RequestHeader(AgentController.TOKEN_HEADER) String token,
                                                 @PathVariable String fileId,
                                                 HttpServletRequest request) {
        agentService.authenticate(token);
        Path file = assetService.tempFile(fileId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.getFileName() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.toFile().length())
                .body(new FileSystemResource(file));
    }
}
