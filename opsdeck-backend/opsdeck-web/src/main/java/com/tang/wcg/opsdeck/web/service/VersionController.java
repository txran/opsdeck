package com.tang.wcg.opsdeck.web.service;

import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionService;
import com.tang.wcg.opsdeck.application.version.AppVersionVO;
import com.tang.wcg.opsdeck.common.result.Result;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;

/**
 * 服务版本库接口（技术设计 8.4）。
 * <p>
 * build_no 由服务端分配，上传表单没有这个输入框；同版本多份由用户按 versionId 明确选。
 */
@RestController
@RequestMapping("/api/service/version")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('service:query')")
public class VersionController {

    private final AppVersionService versionService;

    @PostMapping("/upload")
    @PreAuthorize("hasAuthority('version:upload')")
    public Result<String> upload(@RequestParam Long serviceId,
                                 @RequestParam String versionNo,
                                 @RequestParam(required = false) String changeNote,
                                 @RequestParam("file") MultipartFile file) {
        return Result.ok(String.valueOf(versionService.upload(serviceId, file, versionNo, changeNote)));
    }

    @GetMapping("/page")
    public Result<List<AppVersionVO>> page(@RequestParam Long serviceId) {
        return Result.ok(versionService.list(serviceId));
    }

    @PostMapping("/setEnabled")
    @PreAuthorize("hasAuthority('version:enable') or hasAuthority('version:disable')")
    public Result<Void> setEnabled(@RequestParam Long versionId, @RequestParam boolean enabled) {
        versionService.setEnabled(versionId, enabled);
        return Result.ok();
    }

    @PostMapping("/delete")
    @PreAuthorize("hasAuthority('version:clean')")
    public Result<Void> delete(@RequestParam Long versionId) {
        versionService.delete(versionId);
        return Result.ok();
    }

    /** 显式清理物理文件；仅禁用版本可清理（PRD FR-08） */
    @PostMapping("/cleanFile")
    @PreAuthorize("hasAuthority('version:clean')")
    public Result<Void> cleanFile(@RequestParam Long versionId) {
        versionService.cleanFile(versionId);
        return Result.ok();
    }

    @GetMapping("/download")
    @PreAuthorize("hasAuthority('version:download')")
    public ResponseEntity<StreamingResponseBody> download(@RequestParam Long versionId) {
        // 必须在提交响应头之前确认文件存在，否则会先发 200 再返回 0 字节
        if (!versionService.exists(versionId)) {
            return ResponseEntity.notFound().build();
        }
        AppVersion version = versionService.getByIdOrThrow(versionId);
        String fileName = version.getFileName() == null ? "version.jar" : version.getFileName();
        StreamingResponseBody body = out -> versionService.download(versionId, out);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(body);
    }
}
