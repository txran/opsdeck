package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 服务器主目录文件浏览：用于选择实例安装目录。
 * <p>
 * 只能查看和新建登录用户主目录（~）以内的文件夹，不允许越出主目录；
 * SSH 与 Agent 通道复用同一套远程命令。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServerDirService {

    private final RemoteChannelFactory channelFactory;
    private final ServerService serverService;

    public record Entry(String name, String path, boolean directory) {
    }

    public record DirListing(String home, String path, String parent, List<Entry> entries) {
    }

    public DirListing browse(ServerDirRequest request) {
        try (RemoteChannel channel = open(request)) {
            channel.connect();
            String home = readHome(channel);
            String target = normalizeInHome(request.getPath(), home);
            ExecResult result = channel.execute(new RemoteCommand.DirList(target));
            if (!result.isOk() && !target.equals(home)) {
                target = home;
                result = channel.execute(new RemoteCommand.DirList(home));
            }
            if (!result.isOk()) {
                throw dirError(result);
            }
            List<Entry> entries = parseEntries(result.stdout(), target);
            String parent = target.equals(home) ? null : parentInHome(target, home);
            return new DirListing(home, target, parent, entries);
        }
    }

    public String createDir(ServerDirRequest request) {
        String name = request.getName() == null ? "" : request.getName().trim();
        if (!PathUtil.isSafeSegment(name)) {
            throw BizException.paramError("文件夹名称只能包含字母、数字和 . - _，且不能是 . 或 ..");
        }
        try (RemoteChannel channel = open(request)) {
            channel.connect();
            String home = readHome(channel);
            String parent = StringUtils.hasText(request.getPath())
                    ? PathUtil.normalizeDir(request.getPath().trim())
                    : home;
            if (!isInHome(parent, home)) {
                throw BizException.paramError("只能在主目录内浏览和新建文件夹");
            }
            String newPath = PathUtil.normalizeDir(parent.equals("/") ? "/" + name : parent + "/" + name);
            if (!isInHome(newPath, home)) {
                throw BizException.paramError("只能在自己主目录下新建文件夹");
            }
            ExecResult result = channel.execute(new RemoteCommand.DirCreate(newPath));
            if (!result.isOk()) {
                throw dirError(result);
            }
            return newPath;
        }
    }

    private RemoteChannel open(ServerDirRequest request) {
        if (request.getServerId() != null) {
            return channelFactory.open(serverService.getByIdInScopeOrThrow(request.getServerId()));
        }
        ServerTestConnectionRequest target = new ServerTestConnectionRequest();
        target.setHostIp(request.getHostIp());
        target.setAccessPort(request.getAccessPort());
        target.setSshUser(request.getSshUser());
        target.setAccessType(request.getAccessType());
        target.setAuthSecret(request.getAuthSecret());
        target.setKeyPassphrase(request.getKeyPassphrase());
        return channelFactory.open(target.toSshInfo());
    }

    private static String readHome(RemoteChannel channel) {
        ExecResult result = channel.execute(new RemoteCommand.HomeDir());
        String home = result.isOk() && result.stdout() != null
                ? result.stdout().lines().findFirst().orElse("").trim()
                : null;
        if (!PathUtil.isSafeAbsolutePath(home)) {
            throw new BizException(ServerErrorCode.HOME_DIR_UNRESOLVED);
        }
        return PathUtil.normalizeDir(home);
    }

    private static String normalizeInHome(String path, String home) {
        if (!StringUtils.hasText(path)) {
            return home;
        }
        String normalized = PathUtil.normalizeDir(path.trim());
        return isInHome(normalized, home) ? normalized : home;
    }

    private static boolean isInHome(String path, String home) {
        if (!PathUtil.isSafeAbsolutePath(path)) {
            return false;
        }
        String normalized = PathUtil.normalizeDir(path);
        if (normalized.equals(home)) {
            return true;
        }
        return normalized.startsWith(home.equals("/") ? "/" : home + "/");
    }

    private static String parentInHome(String path, String home) {
        if (path.equals(home)) {
            return null;
        }
        int idx = path.lastIndexOf('/');
        if (idx <= 0) {
            return home;
        }
        String parent = path.substring(0, idx);
        return isInHome(parent, home) ? parent : home;
    }

    private static List<Entry> parseEntries(String stdout, String dir) {
        List<Entry> entries = new ArrayList<>();
        if (stdout == null) {
            return entries;
        }
        for (String line : stdout.split("\\R")) {
            if (line.length() < 3) {
                continue;
            }
            char type = line.charAt(0);
            if ((type != 'D' && type != 'F') || line.charAt(1) != '\t') {
                continue;
            }
            String name = line.substring(2);
            if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
                continue;
            }
            String path = PathUtil.normalizeDir(dir.equals("/") ? "/" + name : dir + "/" + name);
            entries.add(new Entry(name, path, type == 'D'));
        }
        entries.sort(Comparator.comparing(Entry::directory).reversed()
                .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return entries;
    }

    private static BizException dirError(ExecResult result) {
        String reason = result.stderr() != null && !result.stderr().isBlank()
                ? result.stderr().trim()
                : "远程命令执行失败（退出码 " + result.exitStatus() + "）";
        return new BizException(ServerErrorCode.DIR_OPERATION_FAILED,
                ServerErrorCode.DIR_OPERATION_FAILED.format(reason));
    }
}
