package com.tang.wcg.omp.system.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.common.exception.BizException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 系统配置的读取、校验与保存（ADR-016）。
 * <p>
 * 启动时全量加载到内存，读取不查库；保存先校验、再落库、最后刷新缓存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysConfigService {

    private final SysConfigMapper configMapper;

    private final Map<String, SysConfig> cache = new ConcurrentHashMap<>();

    /** 启动时加载；表不存在或读取失败会让平台启动失败，这是有意的——配置是运行前置。 */
    @PostConstruct
    public void reload() {
        List<SysConfig> rows = configMapper.selectList(
                Wrappers.<SysConfig>lambdaQuery().orderByAsc(SysConfig::getId));
        Map<String, SysConfig> next = new HashMap<>();
        for (SysConfig row : rows) {
            next.put(row.getConfigKey(), row);
        }
        cache.clear();
        cache.putAll(next);
        log.info("系统配置已加载 {} 项", next.size());
    }

    public String get(String key) {
        SysConfig config = cache.get(key);
        if (config == null) {
            throw BizException.paramError("未知配置项：" + key);
        }
        return config.getConfigValue();
    }

    public int getInt(String key) {
        return Integer.parseInt(get(key).trim());
    }

    public boolean getBool(String key) {
        return Boolean.parseBoolean(get(key).trim());
    }

    public List<SysConfigVO> list() {
        return cache.values().stream()
                .sorted(Comparator.comparing(SysConfig::getId))
                .map(config -> new SysConfigVO(config.getConfigKey(), config.getConfigValue(),
                        config.getValueType(), config.getConfigGroup(), config.getDescription(),
                        !Boolean.FALSE.equals(config.getEditable())))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(List<SysConfigItem> items) {
        if (items == null || items.isEmpty()) {
            throw BizException.paramError("没有需要保存的配置项");
        }
        for (SysConfigItem item : items) {
            String error = SysConfigRules.validate(item.configKey(), item.configValue());
            if (error != null) {
                throw BizException.paramError(error);
            }
            SysConfig existing = cache.get(item.configKey());
            if (existing == null) {
                throw BizException.paramError("未知配置项：" + item.configKey());
            }
            if (Boolean.FALSE.equals(existing.getEditable())) {
                throw BizException.paramError("配置项 " + item.configKey() + " 为只读项，不允许修改");
            }
            SysConfig patch = new SysConfig();
            patch.setId(existing.getId());
            patch.setConfigValue(item.configValue().trim());
            configMapper.updateById(patch);
        }
        reload();
        log.info("系统配置已更新 {} 项", items.size());
    }
}
