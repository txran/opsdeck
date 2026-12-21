import request from './request'

export function login(data) {
  return request.post('/auth/login', data)
}

export function selectScope(data) {
  return request.post('/auth/selectScope', data)
}

export function switchScope(data) {
  return request.post('/auth/switchScope', data)
}

export function scopes() {
  return request.get('/auth/scopes')
}

export function me() {
  return request.get('/auth/me')
}

export function logout() {
  return request.post('/auth/logout')
}

export function changePassword(data) {
  return request.post('/auth/changePassword', data)
}
