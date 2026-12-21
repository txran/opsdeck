import request from './request'

/** 实例分页：pageNum、pageSize、serviceId、serverId、status、keyword */
export function pageInstances(params) {
  return request.get('/instance/page', { params })
}

/** 某服务或某服务器下的实例（二选一） */
export function listInstances({ serviceId, serverId }) {
  return request.get('/instance/list', { params: { serviceId, serverId } })
}

export function getInstance(instanceId) {
  return request.get('/instance/detail', { params: { instanceId } })
}

/** 改启动配置：JDK（JAVA_HOME）、启动命令、JVM 参数、程序参数、环境变量 */
export function updateInstanceConfig(instanceId, data) {
  return request.post('/instance/updateConfig', data, { params: { instanceId } })
}

export function startInstance(instanceId) {
  return request.post('/instance/start', null, { params: { instanceId } })
}

export function stopInstance(instanceId) {
  return request.post('/instance/stop', null, { params: { instanceId } })
}

export function restartInstance(instanceId) {
  return request.post('/instance/restart', null, { params: { instanceId } })
}

/** 批量启停：action 取 START / STOP / RESTART */
export function batchInstance(action, instanceIds) {
  return request.post('/instance/batchStartStop', { action, instanceIds })
}

/** 接管已在运行、但平台没有记录的进程 */
export function adoptInstance(data) {
  return request.post('/instance/adopt', data)
}

/** 日志尾部；lines 默认 200 */
export function getInstanceLog(instanceId, lines = 200) {
  return request.get('/instance/log', { params: { instanceId, lines } })
}

/** 日志下载直链，交给浏览器处理 */
export function instanceLogDownloadUrl(instanceId) {
  return `/api/instance/logDownload?instanceId=${encodeURIComponent(instanceId)}`
}

/** 可回滚的版本（排除当前版本） */
export function listRollbackTargets(instanceId) {
  return request.get('/instance/rollbackTargets', { params: { instanceId } })
}

/** 回滚到指定版本，返回新的部署任务号 */
export function rollbackInstance(instanceId, versionId) {
  return request.post('/instance/rollback', { instanceId, versionId })
}
