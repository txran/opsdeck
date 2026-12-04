import request from './request'

/** 服务分页：pageNum、pageSize、serviceCode、serviceName */
export function pageServices(params) {
  return request.get('/service/page', { params })
}

/** 下拉用：全部服务 */
export function listServices() {
  return request.get('/service/list')
}

export function getService(serviceId) {
  return request.get('/service/detail', { params: { serviceId } })
}

/** 新建服务。serviceCode 会成为服务器上的目录名，创建后不可改 */
export function createService(data) {
  return request.post('/service/create', data)
}

/** 编辑服务（不含 serviceCode） */
export function updateService(id, data) {
  return request.post('/service/update', data, { params: { id } })
}

export function removeService(id) {
  return request.post('/service/delete', null, { params: { id } })
}

// ---------------- 发布记录 ----------------

export function listReleases(serviceId, params = {}) {
  return request.get('/service/release/page', { params: { serviceId, ...params } })
}
