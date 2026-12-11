import { sm2 } from 'sm-crypto'
import { getCryptoParam } from '../api/system'

/**
 * 登录/改密口令：SM2 公钥加密（C1C3C2），带 SM2: 前缀。
 */
export async function encryptPassword(plain) {
  const { publicKey } = await getCryptoParam()
  return 'SM2:' + sm2.doEncrypt(plain, publicKey, 1)
}

export function newNonce() {
  return crypto.randomUUID()
}