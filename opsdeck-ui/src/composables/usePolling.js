import { onBeforeUnmount, onMounted } from 'vue'

/**
 * 轮询（技术设计 9.4）：组件卸载自动停止；fn 返回 false 时表示已到终态，自动停止。
 * 同一时刻只会有一个进行中的请求，避免慢接口叠加。
 *
 * @param {Function} fn        每次执行的异步函数；返回 false 停止轮询
 * @param {number} intervalMs  间隔毫秒
 * @param {boolean} immediate   是否立即执行一次
 */
export function usePolling(fn, intervalMs, immediate = true) {
  let timer = null
  let running = false
  let stopped = false

  async function tick() {
    if (running) return
    running = true
    try {
      const keepGoing = await fn()
      if (keepGoing === false) {
        stop()
        return
      }
    } catch (e) {
      // 单次失败不中断轮询，错误提示由请求拦截器统一处理
    } finally {
      running = false
    }
    if (!stopped) {
      timer = setTimeout(tick, intervalMs)
    }
  }

  function stop() {
    stopped = true
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
  }

  function start() {
    if (stopped) {
      stopped = false
    }
    tick()
  }

  onMounted(() => {
    if (immediate) {
      start()
    }
  })

  onBeforeUnmount(stop)

  return { start, stop }
}
