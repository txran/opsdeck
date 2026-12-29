import { describe, it, expect, vi, beforeEach } from 'vitest'
import { h } from 'vue'
import { mount, flushPromises } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ServerListView from './ServerListView.vue'
import { createRegisterCode, pageServers } from '../../api/server'

vi.mock('vue-router', () => ({
  useRoute: () => ({ meta: { title: '服务器' } })
}))

vi.mock('../../api/server', () => ({
  pageServers: vi.fn(),
  removeServer: vi.fn(),
  createServer: vi.fn(),
  updateServer: vi.fn(),
  testConnection: vi.fn(),
  createRegisterCode: vi.fn()
}))

const RouterLinkStub = {
  props: ['to'],
  setup(props, { slots }) {
    return () => h('a', { href: typeof props.to === 'string' ? props.to : '' }, slots.default?.())
  }
}

const mountView = () =>
  mount(ServerListView, {
    global: {
      plugins: [ElementPlus],
      stubs: { RouterLink: RouterLinkStub }
    }
  })

describe('ServerListView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    pageServers.mockImplementation(async (params) => {
      if (params.serverType === 'APP') {
        return {
          list: [
            {
              id: 1,
              serverName: '节点A',
              serverType: 'APP',
              hostIp: '10.0.0.1',
              accessType: 'SSH_PASSWORD',
              accessPort: 22,
              onlineStatus: 'ONLINE',
              cpuUsage: 10,
              memUsage: 20,
              memUsedMb: 1024,
              memTotalMb: 4096,
              diskUsage: 30,
              diskUsedMb: 30720,
              diskTotalMb: 102400,
              defaultJdkMajor: 21,
              runningCount: 1,
              instanceCount: 2,
              installRootConfigured: true,
              installRoot: '/data/services',
              servicePortStart: 20000,
              servicePortEnd: 29999,
              createTime: '2026-01-01 10:00:00'
            }
          ],
          total: 1
        }
      }
      return { list: [], total: 0 }
    })
  })

  it('挂载后按 APP 类型加载服务器并展示列表行', async () => {
    const wrapper = mountView()
    await flushPromises()
    expect(pageServers).toHaveBeenCalledWith(expect.objectContaining({ serverType: 'APP', pageNum: 1, pageSize: 20 }))
    expect(wrapper.text()).toContain('节点A')
    expect(wrapper.text()).toContain('服务器')
  })

  it('切换到卡片视图后展示服务器卡片与 CPU/内存/磁盘电量环', async () => {
    const wrapper = mountView()
    await flushPromises()
    const cardButton = wrapper.findAll('.el-radio-button').find((btn) => btn.text().includes('卡片'))
    await cardButton.find('input').setValue(true)
    await flushPromises()
    expect(wrapper.findAll('.server-card')).toHaveLength(1)
    expect(wrapper.findAll('.usage-ring')).toHaveLength(3)
    expect(wrapper.find('.usage-ring[aria-label="CPU 10%"]').exists()).toBe(true)
    expect(wrapper.find('.usage-ring[aria-label="内存 20%"]').exists()).toBe(true)
    expect(wrapper.find('.usage-ring[aria-label="磁盘 30%"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('节点A')
  })

  it('运行节点只保留新增服务器按钮，弹窗内提供 SSH 与 Agent 两个模式页', async () => {
    createRegisterCode.mockResolvedValue('CODE123')
    const wrapper = mountView()
    await flushPromises()
    expect(wrapper.findAll('button').some((btn) => btn.text().includes('新增 Agent'))).toBe(false)
    const addButton = wrapper.findAll('button').find((btn) => btn.text().includes('新增服务器'))
    await addButton.trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('SSH 模式')
    expect(wrapper.text()).toContain('Agent 模式')
    const tabs = wrapper.findAll('.mode-tabs .el-tabs__item')
    await tabs[1].trigger('click')
    await flushPromises()
    expect(createRegisterCode).toHaveBeenCalled()
  })

  it('切换到制品库 Tab 后按 REPO 类型重新查询并按新列配置渲染', async () => {
    const wrapper = mountView()
    await flushPromises()
    const tabs = wrapper.findAll('.el-tabs__item')
    await tabs[1].trigger('click')
    await flushPromises()
    expect(pageServers).toHaveBeenCalledWith(expect.objectContaining({ serverType: 'REPO', pageNum: 1, pageSize: 20 }))
    expect(wrapper.text()).toContain('存放根目录')
    expect(wrapper.text()).not.toContain('实例安装目录')
  })
})
