import request from './request'

/**
 * 部署预检。
 * 入参 { serviceId, versionId, items: [{ instanceId?, serverId?, port, jdkPath?, startCmd?, jvmArgs?, progArgs?, envJson? }] }
 */
export function precheckDeploy(data) {
  return request.post('/deploy/precheck', data, { timeout: 120000 })
}

/** 按服务器端口池为新实例分配端口，入参 { serverIds: [] } */
export function allocateDeployPorts(serverIds) {
  return request.post('/deploy/allocate-ports', { serverIds })
}

/** 创建部署任务，返回任务 id */
export function createDeploy(data) {
  return request.post('/deploy/create', data)
}

/** 部署任务分页：pageNum、pageSize、serviceId、status */
export function pageDeploys(params) {
  return request.get('/deploy/page', { params })
}

export function getDeploy(deployId) {
  return request.get('/deploy/detail', { params: { deployId } })
}

/** 失败任务重试 */
export function retryDeploy(deployId) {
  return request.post('/deploy/retry', null, { params: { deployId } })
}
