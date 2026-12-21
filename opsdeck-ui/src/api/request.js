import axios from 'axios'
import { ElMessage } from 'element-plus'

/**
 * 统一请求封装（技术设计 9.4）。
 * - 接口地址用相对路径 /api，由 Nginx（生产）或 Vite 代理（开发）保证同源，前端不写死后端地址。
 * - 响应拦截器统一拆包：code === 0 返回 data；否则弹出错误提示并 reject。
 * - 业务错误一律 HTTP 200、code 非 0，所以只判 code；HTTP 500 时后端也返回统一结构。
 */
const request = axios.create({
  baseURL: '/api',
  timeout: 30000,
  withCredentials: true
})

/** 上传 jar 单独用更长的超时（技术设计 9.4：默认 30 秒，上传 10 分钟） */
export const UPLOAD_TIMEOUT = 10 * 60 * 1000

request.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) {
        return body.data
      }
      const message = body.message || '请求失败'
      ElMessage.error(message)
      return Promise.reject(new Error(message))
    }
    // 非统一结构（例如文件流）原样返回
    return body
  },
  (error) => {
    const status = error?.response?.status
    if (status === 401) {
      if (!window.location.pathname.startsWith('/login')) {
        window.location.assign('/login')
      }
      return Promise.reject(error)
    }
    if (status === 403) {
      ElMessage.error('无权限访问')
      return Promise.reject(error)
    }
    const message = error?.response?.data?.message || error.message || '网络异常'
    ElMessage.error(message)
    return Promise.reject(error)
  }
)

export default request
