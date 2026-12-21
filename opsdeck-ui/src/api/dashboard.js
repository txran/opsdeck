import request from './request'

/** 看板汇总：服务器、服务、实例、部署任务的数量与最近任务 */
export function getDashboardSummary() {
  return request.get('/dashboard/summary')
}
