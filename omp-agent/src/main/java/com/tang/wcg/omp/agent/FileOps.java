package com.tang.wcg.omp.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 文件操作：写脚本、复制/移动、算 MD5（对应平台的 WriteFile、MoveFile、Md5 命令）。
 */
public final class FileOps {

    private FileOps() {
    }

    public static void write(String path, String contentBase64, boolean executable) throws IOException {
        Path target = Path.of(path);
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        byte[] content = Base64.getDecoder().decode(contentBase64);
        Files.write(target, content);
        if (executable) {
            try {
                Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwxr-x---"));
            } catch (UnsupportedOperationException ignored) {
                // 非 POSIX 文件系统忽略
            }
        }
    }

    public static void copy(String from, String to, boolean optional, boolean move) throws IOException {
        Path source = Path.of(from);
        if (!Files.isRegularFile(source)) {
            if (optional) {
                return;
            }
            throw new IOException("源文件不存在：" + from);
        }
        Path target = Path.of(to);
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (move) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        } else {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static String md5(String path) throws IOException {
        Path file = Path.of(path);
        if (!Files.isRegularFile(file)) {
            throw new IOException("文件不存在：" + path);
        }
        try (var in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("MD5 不可用", e);
        }
    }

    /** 目录可写测试：创建目录并写入一个探测文件 */
    public static void ensureWritable(String dir) throws IOException {
        Path path = Path.of(dir);
        Files.createDirectories(path);
        Path probe = Files.createTempFile(path, ".omp-write-", ".tmp");
        Files.writeString(probe, "ok", StandardCharsets.UTF_8);
        Files.deleteIfExists(probe);
    }
}
