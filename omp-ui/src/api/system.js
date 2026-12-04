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
