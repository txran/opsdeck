import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import StatusTag from '../StatusTag.vue'

const MAP = {
  ONLINE: { label: '在线', tag: 'success' }
}

describe('StatusTag', () => {
  it('按映射渲染文案与统一 class', () => {
    const wrapper = mount(StatusTag, {
      props: { map: MAP, value: 'ONLINE' },
      global: { plugins: [ElementPlus] }
    })
    expect(wrapper.text()).toBe('在线')
    expect(wrapper.find('.status-tag').exists()).toBe(true)
  })

  it('未知值原样展示', () => {
    const wrapper = mount(StatusTag, {
      props: { map: MAP, value: 'UNKNOWN' },
      global: { plugins: [ElementPlus] }
    })
    expect(wrapper.text()).toBe('UNKNOWN')
  })
})
