import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus from 'element-plus'
import JobScheduleDialog from './JobScheduleDialog.vue'
import { previewJobSchedule, updateJobSchedule } from '../../api/system'

vi.mock('../../api/system', () => ({
  previewJobSchedule: vi.fn(),
  updateJobSchedule: vi.fn()
}))

const findButton = (wrapper, text) => wrapper.findAll('button').find((btn) => btn.text() === text)

const mountDialog = async (job) => {
  const wrapper = mount(JobScheduleDialog, {
    props: { modelValue: false, job },
    global: { plugins: [ElementPlus], stubs: { teleport: true } }
  })
  await wrapper.setProps({ modelValue: true })
  await flushPromises()
  return wrapper
}

describe('JobScheduleDialog', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    previewJobSchedule.mockResolvedValue([
      '2026-12-30 03:30:00',
      '2026-12-31 03:30:00',
      '2027-01-01 03:30:00'
    ])
    updateJobSchedule.mockResolvedValue()
  })

  it('CRON 任务可预览未来 3 次执行时间', async () => {
    const job = {
      id: '8', jobKey: 'audit-cleanup', jobName: '过期操作台账清理',
      scheduleType: 'CRON', scheduleExpr: '0 30 2 * * ?'
    }
    const wrapper = await mountDialog(job)
    await findButton(wrapper, '预览执行时间').trigger('click')
    await flushPromises()
    expect(previewJobSchedule).toHaveBeenCalledWith({ id: '8', scheduleExpr: '0 30 2 * * ?' })
    expect(wrapper.text()).toContain('2026-12-31 03:30:00')
  })

  it('确认提交修改调度表达式并派发 submitted', async () => {
    const job = {
      id: '3', jobKey: 'metric-collect', jobName: '指标采集',
      scheduleType: 'INTERVAL', scheduleExpr: '60', minSeconds: 10, maxSeconds: 3600
    }
    const wrapper = await mountDialog(job)
    const state = wrapper.vm.$.setupState
    state.form.interval = 120
    await nextTick()
    await findButton(wrapper, '确定').trigger('click')
    await flushPromises()
    expect(updateJobSchedule).toHaveBeenCalledWith({ id: '3', scheduleExpr: '120' })
    expect(wrapper.emitted('submitted')).toBeTruthy()
  })

  it('CRON 任务显示表达式输入框与最小间隔提示', async () => {
    const job = {
      id: '2', jobKey: 'host-meta-sync', jobName: '主机信息同步',
      scheduleType: 'CRON', scheduleExpr: '0 15 3 * * ?'
    }
    const wrapper = await mountDialog(job)
    expect(wrapper.text()).toContain('相邻两次触发间隔不能小于 60 秒')
  })
})
