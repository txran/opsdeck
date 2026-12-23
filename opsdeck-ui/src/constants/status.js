/**
 * 状态文案与颜色集中在这里，与后端枚举一一对应（技术设计 9.4）。
 * tag 的 type 取值：primary / success / warning / danger / info。
 */

export const SERVER_TYPE = {
  APP: { label: '运行节点', tag: 'primary' },
  REPO: { label: '制品库', tag: 'warning' }
}

export const ACCESS_TYPE = {
  SSH_PASSWORD: { label: 'SSH 密码', tag: 'primary' },
  SSH_KEY: { label: 'SSH 密钥', tag: 'primary' },
  AGENT: { label: 'Agent', tag: 'success' }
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

export const DEPLOY_ITEM_STATUS = {
  PENDING: { label: '等待', tag: 'info' },
  RUNNING: { label: '执行中', tag: 'warning' },
  SUCCESS: { label: '成功', tag: 'success' },
  FAIL: { label: '失败', tag: 'danger' }
}

/** 取某个状态映射；未知值原样展示 */
export function entry(map, key) {
  return map[key] || { label: key ?? '-', tag: 'info' }
}
