import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus from 'element-plus'
import ServerFormDialog from './ServerFormDialog.vue'
import { createServer, testConnection } from '../../api/server'

vi.mock('../../api/server', () => ({
  createServer: vi.fn(),
  updateServer: vi.fn(),
  testConnection: vi.fn()
}))

vi.mock('../../utils/sm2', () => ({
  encryptSecret: vi.fn(async (value) => `enc(${value})`)
}))

const findButton = (wrapper, text) => wrapper.findAll('button').find((btn) => btn.text() === text)

const mountDialog = async () => {
  const wrapper = mount(ServerFormDialog, {
    props: { modelValue: false, initialType: 'APP' },
    global: { plugins: [ElementPlus], stubs: { teleport: true } }
  })
  await wrapper.setProps({ modelValue: true })
  await flushPromises()
  return wrapper
}

describe('ServerFormDialog', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    createServer.mockResolvedValue(1)
    testConnection.mockResolvedValue(true)
  })

  it('打开后显示新增服务器标题与底部按钮', async () => {
    const wrapper = await mountDialog()
    expect(wrapper.text()).toContain('新增服务器')
    expect(findButton(wrapper, '测试连接')).toBeTruthy()
    expect(findButton(wrapper, '取消')).toBeTruthy()
    expect(findButton(wrapper, '确定')).toBeTruthy()
  })

  it('测试连接使用加密后的凭证调用接口', async () => {
    const wrapper = await mountDialog()
    const state = wrapper.vm.$.setupState
    state.form.hostIp = '10.0.0.1'
    state.form.authSecret = 'secret'
    await nextTick()
    await findButton(wrapper, '测试连接').trigger('click')
    await flushPromises()
    expect(testConnection).toHaveBeenCalledWith(
      expect.objectContaining({ hostIp: '10.0.0.1', authSecret: 'enc(secret)' })
    )
  })

  it('填写必填项后点击确定创建服务器并派发 saved', async () => {
    const wrapper = await mountDialog()
    const state = wrapper.vm.$.setupState
    state.form.serverName = '新节点'
    state.form.hostIp = '10.0.0.1'
    state.form.authSecret = 'secret'
    await nextTick()
    await findButton(wrapper, '确定').trigger('click')
    await flushPromises()
    expect(createServer).toHaveBeenCalledWith(
      expect.objectContaining({ serverName: '新节点', hostIp: '10.0.0.1', authSecret: 'enc(secret)' })
    )
    expect(wrapper.emitted('saved')).toHaveLength(1)
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([false])
  })
})
