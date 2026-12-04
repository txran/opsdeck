package com.tang.wcg.omp.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 平台配置，统一挂在 omp 前缀下。默认值即技术设计 11.2 的假设值，上线前按实际环境校准。
 */
@Data
@ConfigurationProperties(prefix = "omp")
public class OmpProperties {

    /** 凭证加密相关配置（国密） */
    private final Crypto crypto = new Crypto();

    private final Auth auth = new Auth();
    private final Ssh ssh = new Ssh();
    private final Deploy deploy = new Deploy();
    private final Metric metric = new Metric();
    private final Agent agent = new Agent();
    private final Upload upload = new Upload();

    @Data
    public static class Crypto {
        /** 主密钥，来自环境变量 OMP_CRYPTO_KEY，至少 16 个字符；经 SM3 派生 SM4 密钥 */
        private String key;

        /** SM2 私钥（64 位十六进制），用于解密前端提交的口令；为空则启动时随机生成 */
        private String sm2PrivateKey;

        /** SM2 公钥（04 开头的 130 位十六进制）；为空时由私钥推导 */
        private String sm2PublicKey;
    }

    @Data
    public static class Auth {
        /** 登录鉴权开关，一期固定关闭 */
        private boolean enabled = false;
    }

    @Data
    public static class Ssh {
        /** 连接超时（秒） */
        private int connectTimeoutSec = 10;
        /** 认证超时（秒） */
        private int authTimeoutSec = 10;
        /** 普通远程命令超时（秒） */
        private int commandTimeoutSec = 60;
        /** JDK 扫描超时（秒），服务器侧 290 秒、平台侧上限 300 秒 */
        private int jdkScanTimeoutSec = 300;
    }

    @Data
    public static class Deploy {
        /** 部署后进程确认：检查间隔（秒） */
        private int confirmIntervalSec = 5;
        /** 部署后进程确认：最长等待（秒） */
        private int confirmMaxWaitSec = 60;
        /** 优雅停机等待（秒），超时后强制结束 */
        private int stopGraceSec = 30;
    }

    @Data
    public static class Metric {
        /** 指标采集间隔（秒） */
        private int collectIntervalSec = 60;
        /** 原始值保留天数 */
        private int retainDays = 7;
        /** 小时聚合保留天数 */
        private int aggregateRetainDays = 90;
        /** 列表与详情标红阈值（%） */
        private int warnPercent = 85;
    }

    @Data
    public static class Agent {
        /** 心跳间隔（秒） */
        private int heartbeatIntervalSec = 60;
        /** 连续多久没有心跳判定失联（秒），默认 3 个心跳周期 */
        private int lostAfterSec = 180;
        /** 长轮询挂起时长（秒） */
        private int pollHangSec = 25;
        /** 等待 Agent 回传结果的时长（秒），超时后改为查库 */
        private int resultWaitSec = 90;
        /** 注册码有效期（小时） */
        private int registerCodeTtlHours = 24;
        /** 任务派发后的租约（秒）：超过这个时间还没回传就退回待领取重投 */
        private int taskLeaseSec = 120;
        /** 单个任务最多重投次数 */
        private int taskMaxRetry = 2;
    }

    @Data
    public static class Upload {
        /** 单个 jar 上限（MB） */
        private int maxFileSizeMb = 500;
    }
}
