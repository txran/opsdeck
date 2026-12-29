import { describe, it, expect, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import PageContainer from '../PageContainer.vue'

vi.mock('vue-router', () => ({
  useRoute: () => ({ meta: { title: '服务器' } })
}))

describe('PageContainer', () => {
  it('未传 title 时使用路由 meta.title', () => {
    const wrapper = mount(PageContainer)
    expect(wrapper.find('.page-title').text()).toBe('服务器')
  })

  it('渲染显式标题、描述、extra 与默认插槽', () => {
    const wrapper = mount(PageContainer, {
      props: { title: '节点详情', description: '查看节点信息' },
      slots: { extra: '<button class="test-extra">刷新</button>', default: '<div class="test-body">内容</div>' }
    })
    expect(wrapper.find('.page-title').text()).toBe('节点详情')
    expect(wrapper.find('.page-desc').text()).toBe('查看节点信息')
    expect(wrapper.find('.test-extra').exists()).toBe(true)
    expect(wrapper.find('.test-body').exists()).toBe(true)
  })
})
