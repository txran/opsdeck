package com.tang.wcg.omp.web.system;

import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.common.util.Sm2Util;
import com.tang.wcg.omp.common.work.WorkDirs;
import com.tang.wcg.omp.system.config.SysConfigItem;
import com.tang.wcg.omp.system.config.SysConfigService;
import com.tang.wcg.omp.system.config.SysConfigVO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 系统自检接口：前端首屏、部署脚本、联调时用它确认平台与依赖是否就绪。
 * 只读，不做任何修改。
 * <p>
 * 它探测的是平台自身的依赖（MySQL、Redis、工作目录），没有业务归属，
 * 因此留在接口层而不下沉到功能模块。
 */
@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class SystemController {

    public static final String APP_NAME = "omp";
    public static final String APP_VERSION = "1.0.0-SNAPSHOT";

    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate redisTemplate;
    private final WorkDirs workDirs;
    private final SysConfigService sysConfigService;

    @Data
    public static class PingVO {
        private String app;
        private String version;
        private String db;
        private String redis;
        /** 平台工作目录（jar 所在目录下的 .work） */
        private String workDir;
        private LocalDateTime serverTime;
    }

    @GetMapping("/ping")
    public Result<PingVO> ping() {
        PingVO vo = new PingVO();
        vo.setApp(APP_NAME);
        vo.setVersion(APP_VERSION);
        vo.setDb(probeDb());
        vo.setRedis(probeRedis());
        vo.setWorkDir(workDirs.getWorkDir().toString());
        vo.setServerTime(LocalDateTime.now());
        return Result.ok(vo);
    }

    /** 传输加密参数：算法与密文模式固定，前端按此组装密文 */
    @Data
    public static class CryptoVO {
        private String algorithm = "SM2";
        /** 密文排列：C1C3C2，与 sm-crypto 的 cipherMode=1 一致 */
        private String mode = "C1C3C2";
        /** 未压缩公钥，04 开头的 130 位十六进制 */
        private String publicKey;
        /** 私钥是否来自配置；false 表示每次启动随机生成，仅开发环境可用 */
        private boolean configured;
    }

    /**
     * 下发 SM2 公钥，前端提交口令前用它加密（技术设计第十章）。
     * 公钥是公开信息，接口不需要鉴权；私钥只在平台侧，永不出网。
     */
    @GetMapping("/crypto")
    public Result<CryptoVO> crypto() {
        CryptoVO vo = new CryptoVO();
        vo.setPublicKey(Sm2Util.publicKeyHex());
        vo.setConfigured(Sm2Util.isConfigured());
        return Result.ok(vo);
    }

    /** 系统设置读取：采集开关、间隔、保留天数、探活间隔（ADR-016） */
    @GetMapping("/config")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Result<List<SysConfigVO>> config() {
        return Result.ok(sysConfigService.list());
    }

    /** 系统设置保存：批量提交，写入后热生效 */
    @PostMapping("/config/update")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Result<Void> updateConfig(@RequestBody ConfigUpdateRequest request) {
        sysConfigService.update(request == null ? null : request.items());
        return Result.ok();
    }

    public record ConfigUpdateRequest(List<SysConfigItem> items) {
    }

    private String probeDb() {
        try {
            String version = jdbcTemplate.queryForObject("SELECT VERSION()", String.class);
            return "OK (" + version + ")";
        } catch (Exception e) {
            return "FAIL (" + e.getClass().getSimpleName() + ")";
        }
    }

    private String probeRedis() {
        try {
            String pong = redisTemplate.getConnectionFactory().getConnection().ping();
            return "OK (" + pong + ")";
        } catch (Exception e) {
            return "FAIL (" + e.getClass().getSimpleName() + ")";
        }
    }
}
