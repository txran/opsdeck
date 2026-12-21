package com.tang.wcg.opsdeck.application.version;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.application.AppErrorCode;
import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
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
    private final DataScopeService dataScopeService;

    /** 上传新版本；MD5 相同返回 30012，文件未变。 */
    public Long upload(Long serviceId, MultipartFile file, String versionNo, String changeNote) {
        App app = appMapper.selectById(serviceId);
        if (app == null) {
            throw new BizException(AppErrorCode.APP_NOT_FOUND);
        }
        dataScopeService.requireInScope(app.getDepartmentId(), app.getEnvironmentId());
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
        // 先落临时位置：文件传输可能很慢，不能占着服务行锁，也不能在插库前进正式目录
        VersionStorage.StagedFile staged;
        try {
            staged = storage.stage(file, app.getDepartmentId(), app.getEnvironmentId());
        } catch (IOException e) {
            throw new IllegalStateException("保存 jar 失败：" + e.getMessage(), e);
        }

        boolean promoted = false;
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    Long id = transactionTemplate.execute(status ->
                            doUpload(app, file, versionNo, changeNote, staged));
                    if (id != null) {
                        promoted = true;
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
        } finally {
            if (!promoted) {
                storage.discard(staged);
            }
        }
    }

    private Long doUpload(App app, MultipartFile file, String versionNo, String changeNote,
                          VersionStorage.StagedFile staged) {
        // 同一服务串行上传：MD5 查重与 build_no 分配都在这把行锁内
        appMapper.lockById(app.getId());
        AppVersion duplicate = versionMapper.selectOne(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getServiceId, app.getId())
                .eq(AppVersion::getFileMd5, staged.md5())
                .last("LIMIT 1"));
        if (duplicate != null) {
            throw new BizException(AppErrorCode.VERSION_DUPLICATED,
                    AppErrorCode.VERSION_DUPLICATED.format(duplicate.getVersionNo(), duplicate.getBuildNo()));
        }

        Integer max = versionMapper.selectMaxBuildNo(app.getId(), versionNo);
        int buildNo = (max == null ? 0 : max) + 1;
        String relPath = VersionFileName.relPath(app.getServiceCode(), versionNo, buildNo);

        AppVersion version = new AppVersion();
        version.setDepartmentId(app.getDepartmentId());
        version.setEnvironmentId(app.getEnvironmentId());
        version.setServiceId(app.getId());
        version.setVersionNo(versionNo);
        version.setBuildNo(buildNo);
        version.setFileName(file.getOriginalFilename());
        version.setFilePath(relPath);
        version.setStorageServerId(staged.storageServerId());
        version.setFileSize(staged.size());
        version.setFileMd5(staged.md5());
        version.setChangeNote(StringUtils.hasText(changeNote) ? changeNote.trim() : null);
        version.setEnabled(true);
        version.setUploadTime(LocalDateTime.now().withNano(0));
        versionMapper.insert(version);

        try {
            storage.promote(staged, relPath);
        } catch (IOException e) {
            throw new IllegalStateException("保存 jar 失败：" + e.getMessage(), e);
        }
        // 事务提交失败时把已经挪到正式目录的文件删掉，避免留下孤儿
        registerRollbackCleanup(staged.storageServerId(), relPath);
        log.info("服务 {} 上传版本 {}#{}，{} 字节，md5={}", app.getServiceCode(),
                versionNo, buildNo, staged.size(), staged.md5());
        return version.getId();
    }

    private void registerRollbackCleanup(Long storageServerId, String relPath) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    return;
                }
                try {
                    storage.deleteAt(storageServerId, relPath);
                } catch (Exception e) {
                    log.warn("事务回滚后清理版本文件失败 path={}：{}", relPath, e.getMessage());
                }
            }
        });
    }

    public List<AppVersionVO> list(Long serviceId) {
        App app = appMapper.selectById(serviceId);
        if (app == null) {
            throw new BizException(AppErrorCode.APP_NOT_FOUND);
        }
        dataScopeService.requireInScope(app.getDepartmentId(), app.getEnvironmentId());
        return versionMapper.selectList(Wrappers.<AppVersion>lambdaQuery()
                        .eq(AppVersion::getServiceId, serviceId)
                        .orderByDesc(AppVersion::getVersionNo)
                        .orderByDesc(AppVersion::getBuildNo))
                .stream().map(AppVersionService::toVO).toList();
    }

    public void setEnabled(Long versionId, boolean enabled) {
        AppVersion version = getByIdInScopeOrThrow(versionId);
        if (enabled && !storage.exists(version)) {
            throw BizException.paramError("版本文件已被清理，无法启用；请重新上传该版本");
        }
        AppVersion update = new AppVersion();
        update.setId(version.getId());
        update.setEnabled(enabled);
        versionMapper.updateById(update);
    }

    /** 删除版本只删库记录；被实例引用时拒绝（EX-14/FR-08） */
    public void delete(Long versionId) {
        getByIdInScopeOrThrow(versionId);
        Long used = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getVersionId, versionId));
        if (used != null && used > 0) {
            throw new BizException(AppErrorCode.VERSION_IN_USE);
        }
        versionMapper.deleteById(versionId);
    }

    /** 清理物理文件：仅禁用版本；被实例引用时拒绝；记录保留 */
    public void cleanFile(Long versionId) {
        AppVersion version = getByIdInScopeOrThrow(versionId);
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

    /** 文件是否仍在存储上；记录存在但文件被清理时返回 false */
    public boolean exists(Long versionId) {
        AppVersion version = getByIdInScopeOrThrow(versionId);
        return storage.exists(version);
    }

    /** 下载某一份制品，流式写出 */
    public void download(Long versionId, OutputStream out) {
        AppVersion version = getByIdInScopeOrThrow(versionId);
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

    public AppVersion getByIdInScopeOrThrow(Long versionId) {
        AppVersion version = getByIdOrThrow(versionId);
        dataScopeService.requireInScope(version.getDepartmentId(), version.getEnvironmentId());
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

    }
