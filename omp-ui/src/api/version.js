import request, { UPLOAD_TIMEOUT } from './request'

/** 版本列表：按 versionNo 分组、组内 buildNo 倒序 */
export function listVersions(serviceId) {
  return request.get('/service/version/page', { params: { serviceId } })
}

/** 上传 jar。buildNo 由服务端分配，前端不传。onProgress 收到 0~100 */
export function uploadVersion(serviceId, file, versionNo, changeNote, onProgress) {
  const form = new FormData()
  form.append('file', file)
  form.append('serviceId', serviceId)
  form.append('versionNo', versionNo)
  if (changeNote) {
    form.append('changeNote', changeNote)
  }
  return request.post('/service/version/upload', form, {
    timeout: UPLOAD_TIMEOUT,
    headers: { 'Content-Type': 'multipart/form-data' },
    onUploadProgress: (event) => {
      if (onProgress && event.total) {
        onProgress(Math.round((event.loaded * 100) / event.total))
      }
    }
  })
}

export function setVersionEnabled(versionId, enabled) {
  return request.post('/service/version/setEnabled', null, { params: { versionId, enabled } })
}

export function removeVersion(versionId) {
  return request.post('/service/version/delete', null, { params: { versionId } })
}

/** 清理物理文件：仅禁用且未被实例引用的版本 */
export function cleanVersionFile(versionId) {
  return request.post('/service/version/cleanFile', null, { params: { versionId } })
}

/** 下载直链，交给浏览器处理 */
export function versionDownloadUrl(versionId) {
  return `/api/service/version/download?versionId=${encodeURIComponent(versionId)}`
}
