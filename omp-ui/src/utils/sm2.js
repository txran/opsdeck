import { sm2 } from 'sm-crypto'
import { getCryptoParam } from '../api/system'

/**
 * 口令传输加密（技术设计第十章）：浏览器用平台下发的 SM2 公钥加密，平台用私钥解开。
 * <p>
 * 密文格式 C1C3C2（sm-crypto 的 cipherMode=1），十六进制，前面加 "SM2:" 前缀——
 * 后端据此判断「这是密文」还是「脚本直连传的明文」。
 * <p>
 * 公钥每次页面加载后取一次并缓存：平台未配置固定密钥对时，重启会换一对新密钥，
 * 刷新页面即可继续使用，不会把旧公钥一直用到报错。
 */
const ENVELOPE_PREFIX = 'SM2:'

let publicKeyPromise = null

function loadPublicKey() {
  if (!publicKeyPromise) {
    publicKeyPromise = getCryptoParam()
      .then((data) => {
        if (!data || !data.publicKey) {
          throw new Error('平台未返回 SM2 公钥')
        }
        return data.publicKey
      })
      .catch((error) => {
        // 失败不缓存，下次提交时重试
        publicKeyPromise = null
        throw error
      })
  }
  return publicKeyPromise
}

/**
 * 加密单个口令。空值原样返回（留空表示不修改，不能变成一段密文）。
 * 加密失败直接抛出，不降级成明文——静默降级会让「加密」这件事形同虚设。
 */
export async function encryptSecret(plain) {
  if (!plain) {
    return plain
  }
  const publicKey = await loadPublicKey()
  return ENVELOPE_PREFIX + sm2.doEncrypt(plain, publicKey, 1)
}
