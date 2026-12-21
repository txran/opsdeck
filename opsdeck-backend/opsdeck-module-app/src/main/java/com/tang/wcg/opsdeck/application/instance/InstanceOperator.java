package com.tang.wcg.opsdeck.application.instance;

import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 实例的基础操作：写脚本、启动、停止、确认存活。
 * <p>
 * 部署流程与启停接口都用这一套，保证「部署时怎么起」和「手工点启动时怎么起」完全一致。
 * 所有方法都要传入一个已连接的通道，通道的生命周期由调用方管理。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceOperator {

    private final OpsdeckProperties properties;

    /** 写入 start.sh 与 env.sh，并确保安装目录与 .work 子目录存在 */
    public void writeScripts(RemoteChannel channel, AppInstance instance) {
        String dir = instance.getInstallDir();
        ExecResult ready = channel.execute(new RemoteCommand.DirWriteTest(dir));
        if (!ready.isOk()) {
            throw new BizException(com.tang.wcg.opsdeck.server.manage.ServerErrorCode.INSTALL_ROOT_UNWRITABLE,
                    "实例目录不可创建或不可写：" + dir + " " + shorten(ready.stderr()));
        }
        String command = ScriptRenderer.renderCommand(instance.getStartCmd(), instance.getJdkPath(),
                instance.getJvmArgs(), instance.getProgArgs(), instance.getPort(), dir);
        writeFile(channel, InstanceLayout.startScript(dir), ScriptRenderer.startScript(dir, command), true);
        writeFile(channel, InstanceLayout.envScript(dir),
                ScriptRenderer.envScript(instance.getEnvJson(), instance.getJdkPath()), false);
    }

    /** 执行 start.sh，返回进程号；脚本没写出 pid 时返回 null */
    public Integer start(RemoteChannel channel, AppInstance instance) {
        ExecResult result = channel.execute(new RemoteCommand.StartInstance(instance.getInstallDir()));
        if (!result.isOk()) {
            throw new BizException(com.tang.wcg.opsdeck.application.AppErrorCode.INSTANCE_NOT_FOUND,
                    "启动失败：" + shorten(result.stderr().isBlank() ? result.stdout() : result.stderr()));
        }
        String output = result.stdout() == null ? "" : result.stdout().trim();
        String lastLine = output.isEmpty() ? "" : output.substring(output.lastIndexOf('\n') + 1).trim();
        try {
            return Integer.valueOf(lastLine);
        } catch (NumberFormatException e) {
            log.warn("启动脚本未返回有效进程号 installDir={} output={}", instance.getInstallDir(), output);
            return null;
        }
    }

    /**
     * 优雅停机。返回 true 表示超时后被强制结束（调用方应在结果里提示用户）。
     */
    public boolean stop(RemoteChannel channel, AppInstance instance) {
        ExecResult result = channel.execute(new RemoteCommand.StopInstance(instance.getInstallDir(),
                properties.getDeploy().getStopGraceSec()));
        if (!result.isOk()) {
            throw BizException.paramError("停止失败：" + shorten(result.stderr()));
        }
        return "FORCED".equalsIgnoreCase(result.stdout().trim());
    }

    /** 进程是否存活（核对命令行包含安装目录，避免进程号复用误判） */
    public boolean isRunning(RemoteChannel channel, String installDir) {
        ExecResult result = channel.execute(new RemoteCommand.ProcCheck(installDir));
        return result.isOk() && "RUNNING".equalsIgnoreCase(result.stdout().trim());
    }

    /**
     * 启动后确认进程持续存在：每 confirmIntervalSec 检查一次，最多 confirmMaxWaitSec。
     * 只看进程是否存在，一期不接 Actuator 健康检查（PRD FR-10）。
     */
    public boolean confirmRunning(RemoteChannel channel, String installDir) {
        int interval = Math.max(1, properties.getDeploy().getConfirmIntervalSec());
        int maxWait = Math.max(interval, properties.getDeploy().getConfirmMaxWaitSec());
        int elapsed = 0;
        while (elapsed < maxWait) {
            if (elapsed > 0) {
                sleepSeconds(interval);
            }
            elapsed += interval;
            if (isRunning(channel, installDir)) {
                return true;
            }
        }
        return false;
    }

    private void writeFile(RemoteChannel channel, String path, String content, boolean executable) {
        String base64 = Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8));
        ExecResult result = channel.execute(new RemoteCommand.WriteFile(path, base64, executable));
        if (!result.isOk()) {
            throw BizException.paramError("写入 " + path + " 失败：" + shorten(result.stderr()));
        }
    }

    private static void sleepSeconds(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw BizException.paramError("操作被中断");
        }
    }

    /** 远程错误输出可能很长，只保留前 300 字符，避免撑爆页面提示 */
    public static String shorten(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() <= 300 ? trimmed : trimmed.substring(0, 300) + "…";
    }
}
