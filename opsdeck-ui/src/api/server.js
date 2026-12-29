import request from './request'

/** 分页查询：pageNum、pageSize、keyword、serverType、accessType、onlineStatus */
export function pageServers(params) {
  return request.get('/server/page', { params })
}

/** 下拉用：全部服务器（id、名称、类型、状态） */
export function listServers() {
  return request.get('/server/list')
}

export function getServer(id) {
  return request.get('/server/detail', { params: { id } })
}

/** 新增（SSH 模式）。authSecret 是密码或私钥明文，只在请求体里传一次 */
export function createServer(data) {
  return request.post('/server/create', data)
}

/** 编辑。authSecret / keyPassphrase 留空表示不修改 */
export function updateServer(id, data) {
  return request.post('/server/update', data, { params: { id } })
}

export function removeServer(id) {
  return request.post('/server/delete', null, { params: { id } })
}

/** 测试连接，未保存的表单也可以测 */
export function testConnection(data) {
  return request.post('/server/testConnection', data)
}

/** 浏览服务器登录用户主目录（~）下的文件与文件夹 */
export function browseServerDir(data) {
  return request.post('/server/browseDir', data)
}

/** 在服务器登录用户主目录下新建文件夹 */
export function createServerDir(data) {
  return request.post('/server/createDir', data)
}

// ---------------- JDK 与指标 ----------------

/** 四列 JDK：8/11/17/21 的 JAVA_HOME 与默认标记 */
export function listJdks(serverId) {
  return request.get('/server/jdkList', { params: { id: serverId } })
}

/** 触发一次全盘扫描（异步，用 scanJdksState 查进度） */
export function scanJdks(serverId) {
  return request.post('/server/scanJdk', null, { params: { id: serverId }, timeout: 10000 })
}

export function scanJdksState(serverId) {
  return request.get('/server/scanJdkResult', { params: { id: serverId } })
}

/** 设为该服务器的默认 JDK 主版本 */
export function setDefaultJdk(serverId, defaultJdkMajor) {
  return request.post('/server/setDefaultJdk', null, { params: { id: serverId, defaultJdkMajor } })
}

/** 指标曲线：range 取 1h / 24h / 7d */
export function getServerMetrics(serverId, range = '1h') {
  return request.get('/server/metrics', { params: { id: serverId, range } })
}

/** 生成 Agent 注册码（一次性，默认 24 小时有效），返回注册码字符串 */
export function createRegisterCode() {
  return request.post('/server/createRegisterCode')
}

/** 重置某台 Agent 服务器的令牌 */
export function resetAgentToken(serverId) {
  return request.post('/server/resetToken', null, { params: { id: serverId } })
}

/** 某台服务器上的实例（部署视图） */
export function listServerInstances(serverId) {
  return request.get('/server/instanceList', { params: { id: serverId } })
}
