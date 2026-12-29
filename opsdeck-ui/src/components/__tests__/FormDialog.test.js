import { describe, it, expect, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { nextTick } from 'vue'
import ElementPlus from 'element-plus'
import FormDialog from '../FormDialog.vue'

const findButton = (wrapper, text) => wrapper.findAll('button').find((btn) => btn.text() === text)

const mountDialog = async (options = {}) => {
  const submit = options.submit || vi.fn().mockResolvedValue()
  const wrapper = mount(FormDialog, {
    props: { modelValue: false, title: '编辑', submit, ...(options.props || {}) },
    slots: options.slots || { default: '<div class="dialog-body-probe">内容</div>' },
    global: { plugins: [ElementPlus], stubs: { teleport: true } }
  })
  await wrapper.setProps({ modelValue: true })
  await flushPromises()
  return { wrapper, submit }
}

describe('FormDialog', () => {
  it('渲染标题、默认插槽与底部按钮', async () => {
    const { wrapper } = await mountDialog()
    expect(wrapper.text()).toContain('编辑')
    expect(wrapper.find('.dialog-body-probe').exists()).toBe(true)
    expect(findButton(wrapper, '取消')).toBeTruthy()
    expect(findButton(wrapper, '确定')).toBeTruthy()
  })

  it('点击确定调用 submit，成功后关闭并派发 submitted', async () => {
    const { wrapper, submit } = await mountDialog()
    await findButton(wrapper, '确定').trigger('click')
    await flushPromises()
    expect(submit).toHaveBeenCalledTimes(1)
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([false])
    expect(wrapper.emitted('submitted')).toHaveLength(1)
  })

  it('submit 抛错时保持打开、loading 恢复', async () => {
    const { wrapper } = await mountDialog({ submit: vi.fn().mockRejectedValue(new Error('boom')) })
    await findButton(wrapper, '确定').trigger('click')
    await flushPromises()
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
    expect(wrapper.vm.$.setupState.loading).toBe(false)
  })

  it('提交进行中连续点击确定只调用一次 submit', async () => {
    let resolveSubmit
    const submit = vi.fn(
      () =>
        new Promise((resolve) => {
          resolveSubmit = resolve
        })
    )
    const { wrapper } = await mountDialog({ submit })
    const confirm = findButton(wrapper, '确定')
    await confirm.trigger('click')
    await confirm.trigger('click')
    await nextTick()
    expect(submit).toHaveBeenCalledTimes(1)
    resolveSubmit()
    await flushPromises()
  })

  it('传入 formRef 时校验失败不调用 submit', async () => {
    const validate = vi.fn().mockRejectedValue({ field: 'err' })
    const { wrapper, submit } = await mountDialog({ props: { formRef: { validate } } })
    await findButton(wrapper, '确定').trigger('click')
    await flushPromises()
    expect(validate).toHaveBeenCalled()
    expect(submit).not.toHaveBeenCalled()
  })

  it('渲染 footer-extra 插槽', async () => {
    const { wrapper } = await mountDialog({
      slots: {
        default: '<div>内容</div>',
        'footer-extra': '<button class="extra-probe">测试连接</button>'
      }
    })
    expect(wrapper.find('.extra-probe').exists()).toBe(true)
  })
})
