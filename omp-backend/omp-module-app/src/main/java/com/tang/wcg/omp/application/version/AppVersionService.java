package com.tang.wcg.omp.application.version;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.application.AppErrorCode;
import com.tang.wcg.omp.application.app.App;
import com.tang.wcg.omp.application.app.AppMapper;
import com.tang.wcg.omp.application.instance.AppInstance;
import com.tang.wcg.omp.application.instance.AppInstanceMapper;
import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.util.PathUtil;
import com.tang.wcg.omp.common.work.WorkDirs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * 服务版本（PRD FR-08、技术设计 7.9）。
 * <p>
 * jar 存在平台的 .work/storage 下，按「服务编码/版本号」分目录；上传是流式落盘，不把文件读进内存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppVersionService {

    private final AppMapper appMapper;
    private final AppVersionMapper versionMapper;
    private final AppInstanceMapper instanceMapper;
    private final WorkDirs workDirs;
    private final OmpProperties properties;

    /** 上传新版本：校验后缀、大小、版本号格式与重复，边写边算 MD5 */
    @Transactional(rollbackFor = Exception.class)
    public Long upload(Long appId, MultipartFile file, String versionNo, String changeNote) {
        App app = appMapper.selectById(appId);
        if (app == null) {
            throw new BizException(AppErrorCode.APP_NOT_FOUND);
        }
        if (file == null || file.isEmpty()) {
            throw BizException.paramError("请选择要上传的 jar 文件");
        }
        String originalName = file.getOriginalFilename();
        if (originalName == null || !originalName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            throw new BizException(AppErrorCode.ONLY_JAR_ALLOWED);
        }
        if (versionNo == null || !PathUtil.isSafeSegment(versionNo)) {
            throw BizException.paramError("版本号只能包含字母、数字、点和中划线，例如 1.0.0");
        }
        long limitBytes = (long) properties.getUpload().getMaxFileSizeMb() * 1024 * 1024;
        if (file.getSize() > limitBytes) {
            throw BizException.paramError("jar 文件不能超过 " + properties.getUpload().getMaxFileSizeMb() + "MB");
        }
        Long exists = versionMapper.selectCount(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getAppId, appId)
                .eq(AppVersion::getVersionNo, versionNo));
        if (exists != null && exists > 0) {
            throw new BizException(AppErrorCode.VERSION_DUPLICATED);
        }

        Path targetDir = workDirs.getAppsDir().resolve(app.getServiceCode()).resolve(versionNo);
        Path target = targetDir.resolve("app.jar");
        Path temp = null;
        String md5;
        try {
            Files.createDirectories(targetDir);
            temp = Files.createTempFile(workDirs.getTmpDir(), "upload-", ".jar");
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (InputStream in = file.getInputStream(); OutputStream out = Files.newOutputStream(temp)) {
                try (DigestOutputStream digestOut = new DigestOutputStream(out, digest)) {
                    in.transferTo(digestOut);
                }
                md5 = HexFormat.of().formatHex(digest.digest());
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("保存 jar 失败：" + e.getMessage(), e);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响上传结果
                }
            }
        }

        AppVersion version = new AppVersion();
        version.setAppId(appId);
        version.setVersionNo(versionNo);
        version.setFileName(originalName);
        version.setFilePath(app.getServiceCode() + "/" + versionNo + "/app.jar");
        version.setFileSize(file.getSize());
        version.setFileMd5(md5);
        version.setChangeNote(changeNote);
        version.setEnabled(true);
        version.setUploadTime(LocalDateTime.now().withNano(0));
        versionMapper.insert(version);
        log.info("服务 {} 上传版本 {}，{} 字节，md5={}", app.getServiceCode(), versionNo, file.getSize(), md5);
        return version.getId();
    }

    public List<AppVersionVO> list(Long appId) {
        return versionMapper.selectList(Wrappers.<AppVersion>lambdaQuery()
                        .eq(AppVersion::getAppId, appId)
                        .orderByDesc(AppVersion::getId))
                .stream().map(AppVersionService::toVO).toList();
    }

    public void setEnabled(Long appId, Long versionId, boolean enabled) {
        AppVersion version = getByIdOrThrow(appId, versionId);
        AppVersion update = new AppVersion();
        update.setId(version.getId());
        update.setEnabled(enabled);
        versionMapper.updateById(update);
    }

    /** 删除版本：被实例引用时拒绝（EX-14），避免回滚目标丢失 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long appId, Long versionId) {
        AppVersion version = getByIdOrThrow(appId, versionId);
        Long used = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getVersionId, versionId));
        if (used != null && used > 0) {
            throw new BizException(AppErrorCode.VERSION_IN_USE);
        }
        versionMapper.deleteById(version.getId());
        try {
            Files.deleteIfExists(jarPath(version));
        } catch (IOException e) {
            log.warn("删除 jar 文件失败 {}：{}", version.getFilePath(), e.getMessage());
        }
    }

    public AppVersion getByIdOrThrow(Long appId, Long versionId) {
        AppVersion version = versionMapper.selectById(versionId);
        if (version == null || !appId.equals(version.getAppId())) {
            throw BizException.paramError("版本不存在或不属于该服务");
        }
        return version;
    }

    /** jar 在平台上的实际路径 */
    public Path jarPath(AppVersion version) {
        return workDirs.getAppsDir().resolve(version.getFilePath()).normalize();
    }

    static AppVersionVO toVO(AppVersion version) {
        AppVersionVO vo = new AppVersionVO();
        vo.setId(version.getId());
        vo.setAppId(version.getAppId());
        vo.setVersionNo(version.getVersionNo());
        vo.setFileName(version.getFileName());
        vo.setFileSize(version.getFileSize());
        vo.setFileMd5(version.getFileMd5());
        vo.setChangeNote(version.getChangeNote());
        vo.setEnabled(version.getEnabled());
        vo.setUploadTime(version.getUploadTime());
        vo.setCreateTime(version.getCreateTime());
        return vo;
    }
}
