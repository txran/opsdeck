import request from './request'

export function ping() {
  return request.get('/system/ping')
}

/** SM2 传输加密参数：算法、密文模式与公钥 */
export function getCryptoParam() {
  return request.get('/system/crypto')
}
