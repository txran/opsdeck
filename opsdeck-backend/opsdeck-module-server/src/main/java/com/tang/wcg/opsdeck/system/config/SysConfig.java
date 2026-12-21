package com.tang.wcg.opsdeck.system.config;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 运行期可改的系统配置（表 opsdeck_sys_config，ADR-016）。
 * <p>
 * 键值表：config_value 统一按字符串存，由 value_type 解释；范围校验在
 * {@link SysConfigRules} 里，不落库。
 */
@Getter
@Setter
@TableName("opsdeck_sys_config")
public class SysConfig extends BaseEntity {

    private String configKey;
    private String configValue;
    private String valueType;
    private String configGroup;
    private String description;

    /** 1 页面可改，0 只读内置项 */
    private Boolean editable;
}
