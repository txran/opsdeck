import request from './request'

/** 实例分页：pageNum、pageSize、appId、serverId、status、keyword */
export function pageInstances(params) {
  return request.get('/instances', { params })
}

export function getInstance(id) {
  return request.get(`/instances/${id}`)
}

/** 某台服务器上的实例，服务器详情页用 */
export function listInstancesByServer(serverId) {
  return request.get(`/servers/${serverId}/instances`)
}

/** 改启动配置：JDK、启动命令、JVM 参数、程序参数、环境变量 */
export function updateInstanceConfig(id, data) {
  return request.put(`/instances/${id}/config`, data)
}

export function startInstance(id) {
  return request.post(`/instances/${id}/start`)
}

export function stopInstance(id) {
  return request.post(`/instances/${id}/stop`)
}

export function restartInstance(id) {
  return request.post(`/instances/${id}/restart`)
}

/** 批量启停：action 取 START / STOP / RESTART */
export function batchInstance(action, instanceIds) {
  return request.post('/instances/batch', { action, instanceIds })
}

/** 接管已在运行、但平台没有记录的进程 */
export function adoptInstance(data) {
  return request.post('/instances/adopt', data)
}

/** 日志尾部；lines 默认 200 */
export function getInstanceLog(id, lines = 200) {
  return request.get(`/instances/${id}/log`, { params: { lines } })
}

/** 日志下载直链，交给浏览器处理 */
export function instanceLogDownloadUrl(id) {
  return `/api/instances/${id}/log/download`
}

/** 可回滚的版本（排除当前版本） */
export function listRollbackTargets(id) {
  return request.get(`/instances/${id}/rollback-targets`)
}

/** 回滚到指定版本，返回新的部署任务号 */
export function rollbackInstance(id, versionId) {
  return request.post(`/instances/${id}/rollback`, { versionId })
}
