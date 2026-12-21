package com.tang.wcg.opsdeck.system.config;

/**
 * 系统设置页展示项。不回传主键，页面按 configKey 定位。
 */
public record SysConfigVO(String configKey, String configValue, String valueType,
                          String configGroup, String description, boolean editable) {
}
