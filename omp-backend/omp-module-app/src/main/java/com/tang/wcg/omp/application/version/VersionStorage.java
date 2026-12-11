package com.tang.wcg.omp.application.version;

import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.work.WorkDirs;
import com.tang.wcg.omp.server.channel.ExecResult;
import com.tang.wcg.omp.server.channel.RemoteChannel;
import com.tang.wcg.omp.server.channel.RemoteChannelFactory;
import com.tang.wcg.omp.server.channel.RemoteCommand;
import com.tang.wcg.omp.server.manage.Server;
import com.tang.wcg.omp.server.manage.ServerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

/**
 * 版本库存储（技术设计 7.3、7.9、ADR-008/014）。
 * <p>
 * 有 REPO 服务器时落该机 repo_root（SFTP），否则落平台本机 .work/storage；
 * 两边相对路径一致：{service_code}/{service_code}-{version_no}-{build_no}.jar。
 * <p>
 * 上传分两步：{@link #stage} 先把文件写到临时目录并算 MD5，数据库记录插入成功后
 * 才由 {@link #promote} 挪到正式目录。插库失败只会留下可回收的临时文件，
 * 不会在正式目录产生没有库记录的孤儿 jar。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VersionStorage {

    private final WorkDirs workDirs;
    private final ServerService serverService;
    private final RemoteChannelFactory channelFactory;

    /** 写入临时位置；返回临时路径、落点服务器、大小与 MD5 */
    public StagedFile stage(MultipartFile file, Long departmentId, Long environmentId) throws IOException {
        Server repo = serverService.findRepoServer(departmentId, environmentId);
        return repo == null ? stageLocal(file) : stageRepo(repo, file);
    }

    /** 数据库插入成功后，把临时文件挪到 relPath 对应的正式位置 */
    public void promote(StagedFile staged, String relPath) throws IOException {
        if (staged.storageServerId() == null) {
            Path root = workDirs.getStorageDir();
            Path target = root.resolve(relPath).normalize();
            if (!target.startsWith(root)) {
                throw new IOException("非法的存储路径：" + relPath);
            }
            Files.createDirectories(target.getParent());
            moveWithOrphan(Path.of(staged.tempPath()), target);
            return;
        }

        Server repo = serverService.getByIdOrThrow(staged.storageServerId());
        String root = requireRepoRoot(repo);
        String serviceDir = relPath.substring(0, relPath.indexOf('/'));
        String finalRemote = root + "/" + relPath;
        try (RemoteChannel channel = channelFactory.open(repo)) {
            channel.connect();
            // 服务目录不存在时 mv 会失败；首次上传到 REPO 必须先建目录
            requireOk(channel.execute(new RemoteCommand.DirWriteTest(root + "/" + serviceDir)),
                    "创建版本库服务目录失败");
            // 目标已存在说明有残留或人工放入：先改名 .orphan，不静默覆盖
            ExecResult orphan = channel.execute(new RemoteCommand.MoveFile(
                    finalRemote, finalRemote + ".orphan-" + System.currentTimeMillis()));
            if (!orphan.isOk()) {
                log.debug("目标文件不存在或无法改名，按不存在处理：{}", finalRemote);
            }
            requireOk(channel.execute(new RemoteCommand.MoveFile(staged.tempPath(), finalRemote)),
                    "移动版本文件失败");
        }
    }

    /** 丢弃临时文件；用于查重失败、插库失败或事务回滚 */
    public void discard(StagedFile staged) {
        if (staged == null) {
            return;
        }
        if (staged.storageServerId() == null) {
            try {
                Files.deleteIfExists(Path.of(staged.tempPath()));
            } catch (IOException e) {
                log.warn("清理临时文件失败 path={}：{}", staged.tempPath(), e.getMessage());
            }
            return;
        }
        try {
            Server repo = serverService.getByIdOrThrow(staged.storageServerId());
            try (RemoteChannel channel = channelFactory.open(repo)) {
                channel.connect();
                channel.execute(new RemoteCommand.DeleteFile(staged.tempPath()));
            }
        } catch (Exception e) {
            log.warn("清理版本库临时文件失败 path={}：{}", staged.tempPath(), e.getMessage());
        }
    }

    /** 打开制品流；调用方负责 close（close 会一并关闭 REPO 通道） */
    public InputStream open(AppVersion version) throws IOException {
        if (version.getStorageServerId() == null) {
            return Files.newInputStream(localPath(version));
        }
        Server repo = serverService.getByIdOrThrow(version.getStorageServerId());
        String root = requireRepoRoot(repo);
        RemoteChannel channel = channelFactory.open(repo);
        channel.connect();
        try {
            InputStream raw = channel.download(root + "/" + version.getFilePath());
            return new FilterInputStream(raw) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        channel.close();
                    }
                }
            };
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
    }

    public boolean exists(AppVersion version) {
        if (version.getStorageServerId() == null) {
            return Files.isRegularFile(localPath(version));
        }
        try (RemoteChannel channel = channelFactory.open(serverService.getByIdOrThrow(version.getStorageServerId()))) {
            channel.connect();
            Server repo = serverService.getByIdOrThrow(version.getStorageServerId());
            ExecResult result = channel.execute(new RemoteCommand.Md5(
                    requireRepoRoot(repo) + "/" + version.getFilePath()));
            return result.isOk() && result.stdout() != null && !result.stdout().isBlank();
        } catch (Exception e) {
            log.warn("检查版本文件失败 path={}：{}", version.getFilePath(), e.getMessage());
            return false;
        }
    }

    /** 显式清理物理文件；被实例引用由 Service 层先行校验 */
    public void deleteFile(AppVersion version) throws IOException {
        deleteAt(version.getStorageServerId(), version.getFilePath());
    }

    /** 删除某个存储根下的文件；也用于事务回滚时清理已经 promote 的文件 */
    public void deleteAt(Long storageServerId, String relPath) throws IOException {
        if (storageServerId == null) {
            Files.deleteIfExists(localPath(relPath));
            return;
        }
        Server repo = serverService.getByIdOrThrow(storageServerId);
        try (RemoteChannel channel = channelFactory.open(repo)) {
            channel.connect();
            ExecResult result = channel.execute(new RemoteCommand.DeleteFile(
                    requireRepoRoot(repo) + "/" + relPath));
            if (!result.isOk()) {
                throw new IOException("删除版本文件失败：" + result.stderr());
            }
        }
    }

    public boolean repoConfigured() {
        return serverService.findRepoServer() != null;
    }

    private StagedFile stageLocal(MultipartFile file) throws IOException {
        Path temp = Files.createTempFile(workDirs.getTmpDir(), "upload-", ".part");
        try {
            String md5 = copyWithDigest(file.getInputStream(), temp);
            return new StagedFile(temp.toString(), null, Files.size(temp), md5);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
    }

    private StagedFile stageRepo(Server repo, MultipartFile file) throws IOException {
        if (repo.getAccessType() == null || !repo.getAccessType().isSsh()) {
            throw BizException.paramError("版本库服务器必须配置 SSH 凭证，上传走 SFTP");
        }
        String root = requireRepoRoot(repo);
        String tempRemote = root + "/.tmp/" + UUID.randomUUID() + ".part";
        String md5;
        try (RemoteChannel channel = channelFactory.open(repo)) {
            channel.connect();
            requireOk(channel.execute(new RemoteCommand.DirWriteTest(root + "/.tmp")), "创建版本库临时目录失败");
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (InputStream in = file.getInputStream();
                 DigestInputStream digestIn = new DigestInputStream(in, digest)) {
                channel.upload(digestIn, tempRemote);
            }
            md5 = HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("MD5 不可用", e);
        } catch (IOException | RuntimeException e) {
            // 上传中断时清掉远端半截文件，避免 .tmp 无限增长
            deleteQuietly(repo, tempRemote);
            throw e;
        }
        return new StagedFile(tempRemote, repo.getId(), file.getSize(), md5);
    }

    private void deleteQuietly(Server repo, String remotePath) {
        try (RemoteChannel channel = channelFactory.open(repo)) {
            channel.connect();
            channel.execute(new RemoteCommand.DeleteFile(remotePath));
        } catch (Exception e) {
            log.warn("清理版本库临时文件失败 path={}：{}", remotePath, e.getMessage());
        }
    }

    private Path localPath(AppVersion version) {
        return localPath(version.getFilePath());
    }

    private Path localPath(String relPath) {
        return workDirs.getStorageDir().resolve(relPath).normalize();
    }

    private static String requireRepoRoot(Server repo) {
        if (repo.getRepoRoot() == null || repo.getRepoRoot().isBlank()) {
            throw BizException.paramError("版本库服务器未配置存放根目录");
        }
        return repo.getRepoRoot();
    }

    private static String copyWithDigest(InputStream in, Path target) throws IOException {
        try (InputStream source = in) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (DigestInputStream digestIn = new DigestInputStream(source, digest);
                 var out = Files.newOutputStream(target)) {
                digestIn.transferTo(out);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("MD5 不可用", e);
        }
    }

    private static void moveWithOrphan(Path temp, Path target) throws IOException {
        if (Files.exists(target)) {
            Path orphan = target.resolveSibling(target.getFileName() + ".orphan-" + System.currentTimeMillis());
            Files.move(target, orphan, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void requireOk(ExecResult result, String message) throws IOException {
        if (!result.isOk()) {
            throw new IOException(message + "：" + result.stderr());
        }
    }

    /** 一次暂存结果：tempPath 在本机是绝对路径，在 REPO 上是远端绝对路径 */
    public record StagedFile(String tempPath, Long storageServerId, long size, String md5) {
    }
}