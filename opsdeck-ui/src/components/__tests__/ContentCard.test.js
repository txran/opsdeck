import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import ContentCard from '../ContentCard.vue'

describe('ContentCard', () => {
  it('渲染标题、extra 与默认插槽', () => {
    const wrapper = mount(ContentCard, {
      props: { title: '基本信息' },
      slots: { extra: '<button class="card-extra-test">编辑</button>', default: '<div class="card-body-test">内容</div>' }
    })
    expect(wrapper.find('.card-title').text()).toBe('基本信息')
    expect(wrapper.find('.card-extra-test').exists()).toBe(true)
    expect(wrapper.find('.card-body-test').exists()).toBe(true)
  })

  it('padding 默认 20px 且可覆盖', () => {
    expect(mount(ContentCard).attributes('style')).toContain('padding: 20px')
    expect(mount(ContentCard, { props: { padding: '0px' } }).attributes('style')).toContain('padding: 0px')
  })
})
