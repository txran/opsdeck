/**
 * 状态文案与颜色集中在这里，与后端枚举一一对应（技术设计 9.4）。
 * tag 的 type 取值：primary / success / warning / danger / info。
 */

export const SERVER_TYPE = {
  APP: { label: '运行节点', tag: 'info' },
  REPO: { label: '制品库', tag: 'info' }
}

export const ACCESS_TYPE = {
  SSH_PASSWORD: { label: 'SSH 密码', tag: 'info' },
  SSH_KEY: { label: 'SSH 密钥', tag: 'info' },
  AGENT: { label: 'Agent', tag: 'info' }
}

export const ONLINE_STATUS = {
  ONLINE: { label: '在线', tag: 'success' },
  OFFLINE: { label: '离线', tag: 'info' },
  LOST: { label: '失联', tag: 'danger' }
}

export const INSTANCE_STATUS = {
  DEPLOYING: { label: '部署中', tag: 'warning' },
  STARTING: { label: '启动中', tag: 'warning' },
  RUNNING: { label: '运行中', tag: 'success' },
  STOPPING: { label: '停止中', tag: 'warning' },
  STOPPED: { label: '已停止', tag: 'info' },
  DEPLOY_FAILED: { label: '部署失败', tag: 'danger' },
  ABNORMAL_EXIT: { label: '异常退出', tag: 'danger' },
  UNKNOWN: { label: '未知', tag: 'info' }
}

export const DEPLOY_TASK_STATUS = {
  RUNNING: { label: '进行中', tag: 'warning' },
  SUCCESS: { label: '成功', tag: 'success' },
  PARTIAL_FAIL: { label: '部分失败', tag: 'danger' },
  FAIL: { label: '失败', tag: 'danger' },
  INTERRUPTED: { label: '中断', tag: 'info' }
}

export const DEPLOY_TASK_TYPE = {
  DEPLOY: { label: '部署', tag: 'primary' },
  ROLLBACK: { label: '回滚', tag: 'warning' }
}

export const DEPLOY_ITEM_STATUS = {
  PENDING: { label: '等待', tag: 'info' },
  RUNNING: { label: '执行中', tag: 'warning' },
  SUCCESS: { label: '成功', tag: 'success' },
  FAIL: { label: '失败', tag: 'danger' }
}

export const ENABLE_STATUS = {
  ENABLED: { label: '启用', tag: 'success' },
  DISABLED: { label: '禁用', tag: 'info' }
}

export const ROLE_TYPE = {
  BUILT_IN: { label: '内置', tag: 'warning' },
  CUSTOM: { label: '自定义', tag: 'info' }
}

export const PERM_TYPE = {
  DIR: { label: '目录', tag: 'info' },
  MENU: { label: '菜单', tag: 'success' },
  BUTTON: { label: '按钮', tag: 'warning' }
}

export const JDK_CONFIG_STATUS = {
  CONFIGURED: { label: '已配置', tag: 'success' },
  UNCONFIGURED: { label: '未配置', tag: 'info' }
}

export const RELEASE_RESULT = {
  SUCCESS: { label: '成功', tag: 'success' },
  FAIL: { label: '失败', tag: 'danger' }
}

export const RELEASE_ACTION = {
  DEPLOY: { label: '部署', tag: 'primary' },
  ROLLBACK: { label: '回滚', tag: 'warning' },
  START: { label: '启动', tag: 'success' },
  STOP: { label: '停止', tag: 'info' },
  ADOPT: { label: '纳管', tag: 'info' },
  RESTART: { label: '重启', tag: 'warning' }
}

export const AUDIT_RESULT = {
  true: { label: '成功', tag: 'success' },
  false: { label: '失败', tag: 'danger' }
}


export const JOB_GROUP = {
  SERVER: { label: '服务器', tag: 'primary' },
  METRIC: { label: '指标', tag: 'success' },
  INSTANCE: { label: '实例', tag: 'warning' },
  AUDIT: { label: '台账', tag: 'info' }
}

export const SCHEDULE_TYPE = {
  INTERVAL: { label: '固定间隔', tag: 'info' },
  CRON: { label: 'Cron', tag: 'primary' }
}

/** 取某个状态映射；未知值原样展示 */
export function entry(map, key) {
  return map[key] || { label: key ?? '-', tag: 'info' }
}
