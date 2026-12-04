import request from './request'

/** 分页查询：pageNum、pageSize、keyword、accessType、onlineStatus、groupName */
export function pageServers(params) {
  return request.get('/servers', { params })
}

export function getServer(id) {
  return request.get(`/servers/${id}`)
}

/** 新增（SSH 模式）。authSecret 是密码或私钥明文，只在请求体里传一次 */
export function createServer(data) {
  return request.post('/servers', data)
}

/** 编辑。authSecret / keyPassphrase 留空表示不修改 */
export function updateServer(id, data) {
  return request.put(`/servers/${id}`, data)
}

export function removeServer(id) {
  return request.delete(`/servers/${id}`)
}

/** 测试连接，未保存的表单也可以测 */
export function testConnection(data) {
  return request.post('/servers/test-connection', data)
}

// ---------------- JDK 与指标 ----------------

/** 已扫描到的 JDK 列表 */
export function listJdks(serverId) {
  return request.get(`/servers/${serverId}/jdks`)
}

/** 触发一次全盘扫描（异步，用 scanJdksState 查进度） */
export function scanJdks(serverId) {
  return request.post(`/servers/${serverId}/jdk/scan`, null, { timeout: 10000 })
}

export function scanJdksState(serverId) {
  return request.get(`/servers/${serverId}/jdk/scan`)
}

/** 设为该服务器的默认 JDK */
export function setDefaultJdk(serverId, jdkId) {
  return request.post(`/servers/${serverId}/jdks/${jdkId}/default`)
}

/** 指标曲线：range 取 1h / 24h / 7d */
export function getServerMetrics(serverId, range = '1h') {
  return request.get(`/servers/${serverId}/metrics`, { params: { range } })
}

/** 生成 Agent 注册码（一次性，默认 24 小时有效），返回注册码字符串 */
export function createRegisterCode() {
  return request.post('/servers/register-code')
}

/** 重置某台 Agent 服务器的令牌，旧令牌立即失效；新令牌只返回这一次 */
export function resetAgentToken(serverId) {
  return request.post(`/servers/${serverId}/reset-token`)
}
