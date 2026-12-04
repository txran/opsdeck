import request from './request'

/**
 * 部署预检：先连服务器查端口、磁盘、JDK，返回逐实例的结论。
 * 入参 { appId, versionId, items: [{ instanceId?, serverId?, port, jdkPath?, startCmd?, jvmArgs?, progArgs?, envJson? }] }
 */
export function precheckDeploy(data) {
  return request.post('/deploys/precheck', data, { timeout: 120000 })
}

/** 创建部署任务，返回任务 id */
export function createDeploy(data) {
  return request.post('/deploys', data)
}

/** 部署任务分页：pageNum、pageSize、appId、status */
export function pageDeploys(params) {
  return request.get('/deploys', { params })
}

export function getDeploy(id) {
  return request.get(`/deploys/${id}`)
}

/** 失败任务重试 */
export function retryDeploy(id) {
  return request.post(`/deploys/${id}/retry`)
}
