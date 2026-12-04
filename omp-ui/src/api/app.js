import request, { UPLOAD_TIMEOUT } from './request'

/** 服务分页：pageNum、pageSize、keyword、groupName */
export function pageApps(params) {
  return request.get('/apps', { params })
}

export function getApp(id) {
  return request.get(`/apps/${id}`)
}

/** 新建服务。appCode 会成为服务器上的目录名，创建后不可改 */
export function createApp(data) {
  return request.post('/apps', data)
}

/** 编辑服务（不含 appCode） */
export function updateApp(id, data) {
  return request.put(`/apps/${id}`, data)
}

export function removeApp(id) {
  return request.delete(`/apps/${id}`)
}

// ---------------- 版本 ----------------

export function listVersions(appId) {
  return request.get(`/apps/${appId}/versions`)
}

/** 上传 jar。onProgress 收到 0~100 的百分比，用于进度条 */
export function uploadVersion(appId, file, versionNo, changeNote, onProgress) {
  const form = new FormData()
  form.append('file', file)
  form.append('versionNo', versionNo)
  if (changeNote) {
    form.append('changeNote', changeNote)
  }
  return request.post(`/apps/${appId}/versions`, form, {
    timeout: UPLOAD_TIMEOUT,
    headers: { 'Content-Type': 'multipart/form-data' },
    onUploadProgress: (event) => {
      if (onProgress && event.total) {
        onProgress(Math.round((event.loaded * 100) / event.total))
      }
    }
  })
}

export function setVersionEnabled(appId, versionId, enabled) {
  return request.put(`/apps/${appId}/versions/${versionId}/enabled`, { enabled })
}

export function removeVersion(appId, versionId) {
  return request.delete(`/apps/${appId}/versions/${versionId}`)
}

// ---------------- 发布记录 ----------------

export function listReleases(appId) {
  return request.get(`/apps/${appId}/releases`)
}
