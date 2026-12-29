import { describe, it, expect, vi, beforeEach } from 'vitest'
import { h } from 'vue'
import { mount, flushPromises } from '@vue/test-utils'
import ElementPlus, { ElTabs } from 'element-plus'
import ServerListView from './ServerListView.vue'
import { pageServers } from '../../api/server'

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

  it('切换到制品库 Tab 后按 REPO 类型重新查询并按新列配置渲染', async () => {
    const wrapper = mountView()
    await flushPromises()
    const tabs = wrapper.findComponent(ElTabs)
    tabs.vm.$emit('update:modelValue', 'REPO')
    tabs.vm.$emit('tab-change', 'REPO')
    await flushPromises()
    expect(pageServers).toHaveBeenCalledWith(expect.objectContaining({ serverType: 'REPO', pageNum: 1, pageSize: 20 }))
    expect(wrapper.text()).toContain('存放根目录')
    expect(wrapper.text()).not.toContain('实例安装目录')
  })
})
