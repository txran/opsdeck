import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import StatCard from '../StatCard.vue'

describe('StatCard', () => {
  it('渲染标签、数值、单位与 tone class', () => {
    const wrapper = mount(StatCard, {
      props: { label: '运行中实例', value: 12, unit: '个', tone: 'success' },
      slots: { icon: '<span class="test-icon">i</span>', default: '<div class="test-desc">较昨日 +2</div>' }
    })
    expect(wrapper.text()).toContain('运行中实例')
    expect(wrapper.text()).toContain('12')
    expect(wrapper.text()).toContain('个')
    expect(wrapper.find('.stat-card').classes()).toContain('tone-success')
    expect(wrapper.find('.test-icon').exists()).toBe(true)
    expect(wrapper.find('.test-desc').exists()).toBe(true)
  })
})
