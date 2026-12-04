package com.tang.wcg.omp.application.instance;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.wcg.omp.application.app.AppService;
import com.tang.wcg.omp.common.util.CommandGuard;
import com.tang.wcg.omp.common.util.PathUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 启动脚本与环境变量脚本的渲染（技术设计 7.4）。
 * <p>
 * 启动命令是可自定义的模板，支持占位符：{jdk} {jvm} {jar} {args} {port} {dir}。
 * 实例上保存的是模板本身，每次启动时重新渲染，这样换 JDK 路径或改参数后重启即可生效。
 * <p>
 * {jdk} 渲染成 JDK 根目录（JAVA_HOME），因为扫描结果记录的是 .../bin/java 可执行文件路径，
 * 模板里写 {jdk}/bin/java 才不会拼成 .../bin/java/bin/java。
 */
public final class ScriptRenderer {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ScriptRenderer() {
    }

    /**
     * 把扫描得到的 java 可执行文件路径还原成 JDK 根目录。
     * 兼容 .../bin/java 与 .../jre/bin/java 两种布局，传入的已经是目录时原样返回。
     */
    public static String javaHome(String jdkPath) {
        if (jdkPath == null || jdkPath.isBlank()) {
            return "";
        }
        String path = jdkPath.trim();
        if (path.endsWith("/jre/bin/java")) {
            return path.substring(0, path.length() - "/jre/bin/java".length());
        }
        if (path.endsWith("/bin/java")) {
            return path.substring(0, path.length() - "/bin/java".length());
        }
        return path;
    }

    /** 用实例的实际配置渲染启动命令 */
    public static String renderCommand(String template, String jdkPath, String jvmArgs, String progArgs,
                                       int port, String installDir) {
        String cmd = (template == null || template.isBlank()) ? AppService.DEFAULT_START_CMD : template;
        String rendered = cmd
                .replace("{jdk}", javaHome(jdkPath))
                .replace("{jvm}", nvl(jvmArgs))
                .replace("{jar}", installDir + "/app.jar")
                .replace("{port}", String.valueOf(port))
                .replace("{dir}", installDir)
                .replace("{args}", nvl(progArgs));
        // 渲染后的命令会写进脚本，这里再挡一次：配置里没写坏字符，但占位符替换后可能拼出换行
        if (CommandGuard.findForbidden(rendered).isPresent()) {
            throw com.tang.wcg.omp.common.exception.BizException.paramError("启动命令渲染后包含不允许的字符");
        }
        return rendered.trim().replaceAll("\\s+", " ");
    }

    /**
     * 启动脚本。cd 到安装目录，加载环境变量，后台启动并记录进程号。
     * 用 nohup 保证进程脱离当前会话：SSH 断开或 Agent 重启都不会带走服务进程（技术设计 7.5）。
     */
    public static String startScript(String installDir, String command) {
        String dir = PathUtil.shellQuote(installDir);
        return "#!/bin/sh\n"
                + "cd " + dir + " || exit 1\n"
                + "mkdir -p .work/logs .work/tmp .work/backup\n"
                + "[ -f .work/env.sh ] && . ./.work/env.sh\n"
                + "nohup " + command + " > .work/logs/stdout.log 2>&1 &\n"
                + "echo $! > .work/app.pid\n";
    }

    /**
     * 环境变量脚本。envJson 形如 {"SPRING_PROFILES_ACTIVE":"prod"}，
     * 值统一用单引号包裹并转义，避免空格与特殊字符破坏脚本。
     * <p>
     * 先导出实例选定 JDK 的 JAVA_HOME 并把它的 bin 加到 PATH 前面，用户自定义变量在其后覆盖，
     * 这样服务里读 JAVA_HOME、或脚本里直接敲 java 都能拿到实例选的版本，而不是机器自带的那份。
     */
    public static String envScript(String envJson, String jdkPath) {
        StringBuilder sb = new StringBuilder("#!/bin/sh\n");
        String home = javaHome(jdkPath);
        if (!home.isEmpty()) {
            sb.append("export JAVA_HOME=").append(PathUtil.shellQuote(home)).append('\n');
            sb.append("export PATH=\"$JAVA_HOME/bin:$PATH\"").append('\n');
        }
        Map<String, String> env = parseEnv(envJson);
        for (Map.Entry<String, String> entry : env.entrySet()) {
            String key = entry.getKey();
            if (!isValidName(key)) {
                continue;
            }
            sb.append("export ").append(key).append('=').append(PathUtil.shellQuote(entry.getValue())).append('\n');
        }
        return sb.toString();
    }

    /** 解析环境变量 JSON；格式不合法时视为空，不让一次手误阻塞部署 */
    public static Map<String, String> parseEnv(String envJson) {
        if (envJson == null || envJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> raw = JSON.readValue(envJson, new TypeReference<>() {
            });
            Map<String, String> result = new LinkedHashMap<>();
            raw.forEach((k, v) -> result.put(k, v == null ? "" : String.valueOf(v)));
            return result;
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    /** 环境变量名只允许字母、数字、下划线，且不以数字开头 */
    private static boolean isValidName(String name) {
        return name != null && name.matches("^[A-Za-z_][A-Za-z0-9_]*$");
    }

    private static String nvl(String text) {
        return text == null ? "" : text;
    }
}
