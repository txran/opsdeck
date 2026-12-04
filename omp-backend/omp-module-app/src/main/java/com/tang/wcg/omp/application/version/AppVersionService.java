package com.tang.wcg.omp.application.version;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.application.AppErrorCode;
import com.tang.wcg.omp.application.app.App;
import com.tang.wcg.omp.application.app.AppMapper;
import com.tang.wcg.omp.application.instance.AppInstance;
import com.tang.wcg.omp.application.instance.AppInstanceMapper;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.util.PathUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * 服务版本库（PRD FR-08、技术设计 7.9）。
 * <p>
 * 同一版本号可多次上传：MD5 相同拒绝，不同则分配 build_no 并存；
 * 文件按 {service_code}/{service_code}-{version_no}-{build_no}.jar 落盘；
 * 删除只删记录，物理文件走 cleanFile 显式清理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppVersionService {

    private final AppMapper appMapper;
    private final AppVersionMapper versionMapper;
    private final AppInstanceMapper instanceMapper;
    private final VersionStorage storage;
    private final TransactionTemplate transactionTemplate;

    /** 上传新版本；MD5 相同返回 30012，文件未变。 */
    public Long upload(Long serviceId, MultipartFile file, String versionNo, String changeNote) {
        App app = appMapper.selectById(serviceId);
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
        if (versionNo == null || !PathUtil.isSafeSegment(versionNo) || versionNo.length() > 64) {
            throw BizException.paramError("版本号只能包含字母、数字、点和中划线，长度不超过 64，例如 1.0.0");
        }
        String md5 = md5Of(file);
        AppVersion duplicate = versionMapper.selectOne(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getServiceId, serviceId)
                .eq(AppVersion::getFileMd5, md5)
                .last("LIMIT 1"));
        if (duplicate != null) {
            throw new BizException(AppErrorCode.VERSION_DUPLICATED,
                    AppErrorCode.VERSION_DUPLICATED.format(duplicate.getVersionNo(), duplicate.getBuildNo()));
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                Long id = transactionTemplate.execute(status -> doUpload(app, file, versionNo, changeNote, md5));
                if (id != null) {
                    return id;
                }
            } catch (DuplicateKeyException e) {
                if (attempt == 1) {
                    throw BizException.paramError("并发上传冲突，请稍后重试");
                }
                log.warn("build_no 分配冲突，重取一次 serviceId={} versionNo={}", serviceId, versionNo);
            }
        }
        throw BizException.paramError("上传失败，请稍后重试");
    }

    private Long doUpload(App app, MultipartFile file, String versionNo, String changeNote, String md5) {
        Integer max = versionMapper.selectMaxBuildNoForUpdate(app.getId(), versionNo);
        int buildNo = (max == null ? 0 : max) + 1;
        try {
            VersionStorage.StoredFile stored = storage.store(file, app, versionNo, buildNo);
            if (!md5.equalsIgnoreCase(stored.md5())) {
                throw new IllegalStateException("上传过程中文件发生变化，请重新上传");
            }
            AppVersion version = new AppVersion();
            version.setServiceId(app.getId());
            version.setVersionNo(versionNo);
            version.setBuildNo(buildNo);
            version.setFileName(file.getOriginalFilename());
            version.setFilePath(stored.relPath());
            version.setStorageServerId(stored.storageServerId());
            version.setFileSize(stored.size());
            version.setFileMd5(stored.md5());
            version.setChangeNote(StringUtils.hasText(changeNote) ? changeNote.trim() : null);
            version.setEnabled(true);
            version.setUploadTime(LocalDateTime.now().withNano(0));
            versionMapper.insert(version);
            log.info("服务 {} 上传版本 {}#{}，{} 字节，md5={}", app.getServiceCode(),
                    versionNo, buildNo, stored.size(), stored.md5());
            return version.getId();
        } catch (IOException e) {
            throw new IllegalStateException("保存 jar 失败：" + e.getMessage(), e);
        }
    }

    public List<AppVersionVO> list(Long serviceId) {
        return versionMapper.selectList(Wrappers.<AppVersion>lambdaQuery()
                        .eq(AppVersion::getServiceId, serviceId)
                        .orderByDesc(AppVersion::getVersionNo)
                        .orderByDesc(AppVersion::getBuildNo))
                .stream().map(AppVersionService::toVO).toList();
    }

    public void setEnabled(Long versionId, boolean enabled) {
        AppVersion version = getByIdOrThrow(versionId);
        AppVersion update = new AppVersion();
        update.setId(version.getId());
        update.setEnabled(enabled);
        versionMapper.updateById(update);
    }

    /** 删除版本只删库记录；被实例引用时拒绝（EX-14/FR-08） */
    public void delete(Long versionId) {
        getByIdOrThrow(versionId);
        Long used = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getVersionId, versionId));
        if (used != null && used > 0) {
            throw new BizException(AppErrorCode.VERSION_IN_USE);
        }
        versionMapper.deleteById(versionId);
    }

    /** 清理物理文件：仅禁用版本；被实例引用时拒绝；记录保留 */
    public void cleanFile(Long versionId) {
        AppVersion version = getByIdOrThrow(versionId);
        Long used = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getVersionId, versionId));
        if (used != null && used > 0) {
            throw new BizException(AppErrorCode.VERSION_IN_USE);
        }
        if (Boolean.TRUE.equals(version.getEnabled())) {
            throw BizException.paramError("请先禁用该版本，再清理文件");
        }
        try {
            storage.deleteFile(version);
        } catch (IOException e) {
            throw new IllegalStateException("删除版本文件失败：" + e.getMessage(), e);
        }
    }

    /** 下载某一份制品，流式写出 */
    public void download(Long versionId, OutputStream out) {
        AppVersion version = getByIdOrThrow(versionId);
        try (InputStream in = storage.open(version)) {
            in.transferTo(out);
        } catch (IOException e) {
            throw new IllegalStateException("读取版本文件失败：" + e.getMessage(), e);
        }
    }

    public AppVersion getByIdOrThrow(Long versionId) {
        AppVersion version = versionMapper.selectById(versionId);
        if (version == null) {
            throw BizException.paramError("版本不存在：" + versionId);
        }
        return version;
    }

    static AppVersionVO toVO(AppVersion version) {
        AppVersionVO vo = new AppVersionVO();
        vo.setId(version.getId());
        vo.setServiceId(version.getServiceId());
        vo.setVersionNo(version.getVersionNo());
        vo.setBuildNo(version.getBuildNo());
        vo.setDisplayVersion(VersionFileName.display(version.getVersionNo(),
                version.getBuildNo() == null ? 1 : version.getBuildNo()));
        vo.setFileName(version.getFileName());
        vo.setFileSize(version.getFileSize());
        vo.setFileMd5(version.getFileMd5());
        vo.setStorageServerId(version.getStorageServerId());
        vo.setChangeNote(version.getChangeNote());
        vo.setEnabled(version.getEnabled());
        vo.setUploadTime(version.getUploadTime());
        vo.setCreateTime(version.getCreateTime());
        return vo;
    }

    private static String md5Of(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (DigestInputStream digestIn = new DigestInputStream(in, digest)) {
                digestIn.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("计算文件 MD5 失败：" + e.getMessage(), e);
        }
    }
}
