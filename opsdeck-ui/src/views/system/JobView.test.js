import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import ElementPlus, { ElMessageBox } from 'element-plus'
import JobView from './JobView.vue'
import { jobList, setJobEnabled } from '../../api/system'

vi.mock('vue-router', () => ({
  useRoute: () => ({ meta: { title: '定时任务' } })
}))

vi.mock('../../api/system', () => ({
  jobList: vi.fn(),
  setJobEnabled: vi.fn(),
  updateJobSchedule: vi.fn(),
  previewJobSchedule: vi.fn()
}))

const jobs = [
  {
    id: '1',
    jobKey: 'server-probe',
    jobName: '服务器探活',
    jobGroup: 'SERVER',
    scheduleType: 'INTERVAL',
    scheduleExpr: '30',
    enabled: true,
    description: '主动探测服务器在线状态',
    minSeconds: 10,
    maxSeconds: 600,
    nextFireTime: '2026-12-30 10:00:30'
  },
  {
    id: '3',
    jobKey: 'metric-collect',
    jobName: '指标采集',
    jobGroup: 'METRIC',
    scheduleType: 'INTERVAL',
    scheduleExpr: '60',
    enabled: true,
    description: '采集在线服务器指标',
    minSeconds: 10,
    maxSeconds: 3600,
    nextFireTime: '2026-12-30 10:01:00'
  }
]

const mountView = async () => {
  const wrapper = mount(JobView, {
    global: {
      plugins: [ElementPlus],
      stubs: { teleport: true }
    }
  })
  await flushPromises()
  return wrapper
}

describe('JobView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    jobList.mockResolvedValue(jobs)
    setJobEnabled.mockResolvedValue()
  })

  it('加载并展示定时任务、分组、频率与下次执行时间', async () => {
    const wrapper = await mountView()
    expect(jobList).toHaveBeenCalled()
    expect(wrapper.text()).toContain('服务器探活')
    expect(wrapper.text()).toContain('服务器')
    expect(wrapper.text()).toContain('每 30 秒')
    expect(wrapper.text()).toContain('2026-12-30 10:00:30')
  })

  it('普通任务切换启停直接调用接口并刷新', async () => {
    const wrapper = await mountView()
    const row = wrapper.findAll('.el-table__row').find((r) => r.text().includes('指标采集'))
    await row.find('.el-switch').trigger('click')
    await flushPromises()
    expect(setJobEnabled).toHaveBeenCalledWith({ id: '3', enabled: false })
    expect(jobList).toHaveBeenCalledTimes(2)
  })

  it('停用核心任务需二次确认，取消时不调用接口', async () => {
    vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel')
    const wrapper = await mountView()
    const row = wrapper.findAll('.el-table__row').find((r) => r.text().includes('服务器探活'))
    await row.find('.el-switch').trigger('click')
    await flushPromises()
    expect(ElMessageBox.confirm).toHaveBeenCalled()
    expect(setJobEnabled).not.toHaveBeenCalled()

    ElMessageBox.confirm.mockResolvedValueOnce('confirm')
    await row.find('.el-switch').trigger('click')
    await flushPromises()
    expect(setJobEnabled).toHaveBeenCalledWith({ id: '1', enabled: false })
  })

  it('点击编辑频率打开弹窗并显示任务当前频率', async () => {
    const wrapper = await mountView()
    const row = wrapper.findAll('.el-table__row').find((r) => r.text().includes('指标采集'))
    const edit = row.findAll('button').find((b) => b.text().includes('编辑频率'))
    await edit.trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('编辑频率')
    expect(wrapper.vm.$.setupState.editingJob.jobKey).toBe('metric-collect')
  })
})
