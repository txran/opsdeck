import request from './request'

export function ping() {
  return request.get('/system/ping')
}

/** SM2 传输加密参数：算法、密文模式与公钥 */
export function getCryptoParam() {
  return request.get('/system/crypto')
}

/** 系统设置读取：采集开关、间隔、保留天数、探活间隔 */
export function getConfig() {
  return request.get('/system/config')
}

/** 系统设置保存：items = [{ configKey, configValue }] */
export function updateConfig(items) {
  return request.post('/system/config/update', { items })
}

// ---- 部门 ----
export function deptTree() {
  return request.get('/system/dept/tree')
}

export function createDept(data) {
  return request.post('/system/dept/create', data)
}

export function updateDept(data) {
  return request.post('/system/dept/update', data)
}

export function deleteDept(id) {
  return request.post('/system/dept/delete', null, { params: { id } })
}

export function setDeptStatus(id, enabled) {
  return request.post('/system/dept/setStatus', null, { params: { id, enabled } })
}

// ---- 环境 ----
export function envList(departmentId) {
  return request.get('/system/env/list', { params: { departmentId } })
}

export function createEnv(data) {
  return request.post('/system/env/create', data)
}

export function updateEnv(data) {
  return request.post('/system/env/update', data)
}

export function deleteEnv(id) {
  return request.post('/system/env/delete', null, { params: { id } })
}

export function setEnvStatus(id, enabled) {
  return request.post('/system/env/setStatus', null, { params: { id, enabled } })
}

// ---- 用户 ----
export function userPage(params) {
  return request.get('/system/user/page', { params })
}

export function userDetail(id) {
  return request.get('/system/user/detail', { params: { id } })
}

export function createUser(data) {
  return request.post('/system/user/create', data)
}

export function updateUser(data) {
  return request.post('/system/user/update', data)
}

export function deleteUser(id) {
  return request.post('/system/user/delete', null, { params: { id } })
}

export function setUserStatus(id, enabled) {
  return request.post('/system/user/setStatus', null, { params: { id, enabled } })
}

export function resetUserPassword(data) {
  return request.post('/system/user/resetPassword', data)
}

// ---- 角色 ----
export function rolePage(params) {
  return request.get('/system/role/page', { params })
}

export function roleList() {
  return request.get('/system/role/list')
}

export function roleDetail(id) {
  return request.get('/system/role/detail', { params: { id } })
}

export function createRole(data) {
  return request.post('/system/role/create', data)
}

export function updateRole(data) {
  return request.post('/system/role/update', data)
}

export function deleteRole(id) {
  return request.post('/system/role/delete', null, { params: { id } })
}

export function setRoleStatus(id, enabled) {
  return request.post('/system/role/setStatus', null, { params: { id, enabled } })
}

export function updateRolePermissions(data) {
  return request.post('/system/role/permission/update', data)
}

// ---- 权限 ----
export function permissionTree() {
  return request.get('/system/permission/tree')
}

export function updatePermission(data) {
  return request.post('/system/permission/update', data)
}

// ---- 台账 ----
export function auditPage(params) {
  return request.get('/system/audit/page', { params })
}

export function auditDetail(id) {
  return request.get('/system/audit/detail', { params: { id } })
}

// ---- 定时任务 ----
export function jobList() {
  return request.get('/system/job/list')
}

export function setJobEnabled(data) {
  return request.post('/system/job/setEnabled', data)
}

export function updateJobSchedule(data) {
  return request.post('/system/job/updateSchedule', data)
}

export function previewJobSchedule(data) {
  return request.post('/system/job/preview', data)
}
