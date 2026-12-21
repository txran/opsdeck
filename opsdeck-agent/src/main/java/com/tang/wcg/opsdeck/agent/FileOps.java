package com.tang.wcg.opsdeck.agent;

import java.io.IOException;
import java.io.InputStream;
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

    /**
     * 流式写盘（PUT /files）：写到同目录的 .part 临时文件，算完 MD5 后原子替换。
     *
     * @return 落盘文件的 MD5，供平台比对
     */
    public static String writeStream(InputStream in, String path, long size) throws IOException {
        Path target = Path.of(path);
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = Files.createTempFile(parent == null ? Path.of(".") : parent, ".opsdeck-put-", ".part");
        String md5;
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[128 * 1024];
            int read;
            try (var out = Files.newOutputStream(temp)) {
                while ((read = in.read(buffer)) > 0) {
                    digest.update(buffer, 0, read);
                    out.write(buffer, 0, read);
                }
            }
            md5 = HexFormat.of().formatHex(digest.digest());
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            return md5;
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("MD5 不可用", e);
        } finally {
            Files.deleteIfExists(temp);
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
        Path probe = Files.createTempFile(path, ".opsdeck-write-", ".tmp");
        Files.writeString(probe, "ok", StandardCharsets.UTF_8);
        Files.deleteIfExists(probe);
    }
}
