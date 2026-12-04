package com.tang.wcg.omp.server.agent;

import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.work.WorkDirs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Agent 安装包的登记与分发（技术设计 7.12）。
 * <p>
 * 两个包由构建脚本产出后放入 {@code {平台 jar 目录}/.work/agent/}，平台只负责展示与提供下载，
 * 不做上传。包缺失时安装引导提示「尚未放置安装包」，不影响其他功能。
 */
@Slf4j
@Service
public class AgentAssetService {

    private static final Pattern SAFE_FILE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]*$");
    private static final List<String> SUPPORTED_ARCH = List.of("x64", "arm64");

    private final WorkDirs workDirs;

    /** 包指纹缓存：key 为路径，value 为大小与 MD5，避免每次下载都重算 60MB */
    private final Map<String, PackageMeta> metaCache = new ConcurrentHashMap<>();

    public AgentAssetService(WorkDirs workDirs) {
        this.workDirs = workDirs;
    }

    /** 查询某个架构的安装包；不存在时返回 empty，由调用方提示用户先构建 */
    public Optional<AgentPackage> find(String arch) {
        if (!SUPPORTED_ARCH.contains(arch)) {
            throw BizException.paramError("不支持的架构：" + arch + "，只支持 x64 与 arm64");
        }
        Path dir = workDirs.getAgentDir();
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        try (var stream = Files.list(dir)) {
            Optional<Path> latest = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().matches("omp-agent-.+-linux-" + arch + "\\.tar\\.gz"))
                    .max(java.util.Comparator.comparing(p -> p.getFileName().toString()));
            if (latest.isEmpty()) {
                return Optional.empty();
            }
            Path path = latest.get();
            PackageMeta meta = metaOf(path);
            String fileName = path.getFileName().toString();
            return Optional.of(new AgentPackage(arch, versionOf(fileName), fileName, meta.size, meta.md5,
                    "/api/agent/v1/packages/" + arch + "/download"));
        } catch (IOException e) {
            throw new IllegalStateException("读取 Agent 安装包目录失败：" + e.getMessage(), e);
        }
    }

    /** 安装包文件，供下载接口流式返回 */
    public Path packageFile(String arch) {
        AgentPackage pkg = find(arch).orElseThrow(() -> BizException.paramError(
                "尚未放置 " + arch + " 的 Agent 安装包，请先执行 omp-agent/build.sh " + arch + " 并放入平台 .work/agent/"));
        return workDirs.getAgentDir().resolve(pkg.fileName());
    }

    /** Agent 下载 jar 用的临时文件，fileId 只允许平台生成的文件名，防止目录穿越 */
    public Path tempFile(String fileId) {
        if (fileId == null || !SAFE_FILE_ID.matcher(fileId).matches()) {
            throw BizException.paramError("文件名不合法");
        }
        Path file = workDirs.getTmpDir().resolve(fileId).normalize();
        if (!file.startsWith(workDirs.getTmpDir()) || !Files.isRegularFile(file)) {
            throw BizException.paramError("文件不存在或已过期");
        }
        return file;
    }

    /** 安装脚本：从 classpath 读取，避免脚本内容散落在代码里 */
    public String installScript() {
        try (InputStream in = getClass().getResourceAsStream("/agent/install.sh")) {
            if (in == null) {
                throw new IllegalStateException("安装脚本资源缺失：/agent/install.sh");
            }
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取安装脚本失败：" + e.getMessage(), e);
        }
    }

    private PackageMeta metaOf(Path path) throws IOException {
        String key = path.toString();
        long size = Files.size(path);
        long mtime = Files.getLastModifiedTime(path).toMillis();
        PackageMeta cached = metaCache.get(key);
        if (cached != null && cached.size == size && cached.mtime == mtime) {
            return cached;
        }
        String md5;
        try (InputStream in = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            md5 = HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 不可用", e);
        }
        PackageMeta meta = new PackageMeta(size, mtime, md5);
        metaCache.put(key, meta);
        log.info("Agent 安装包指纹已计算：{} size={} md5={}", path.getFileName(), size, md5);
        return meta;
    }

    /** omp-agent-1.0.0-linux-x64.tar.gz → 1.0.0 */
    private static String versionOf(String fileName) {
        String withoutPrefix = fileName.substring("omp-agent-".length());
        int idx = withoutPrefix.indexOf("-linux-");
        return idx > 0 ? withoutPrefix.substring(0, idx) : "unknown";
    }

    private record PackageMeta(long size, long mtime, String md5) {
    }

    /** 安装包信息，返回给页面与安装脚本 */
    public record AgentPackage(String arch, String version, String fileName, long size, String md5, String downloadUrl) {
    }
}
