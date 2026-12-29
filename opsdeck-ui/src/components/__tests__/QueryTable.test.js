import { describe, it, expect, vi } from 'vitest'
import { reactive, h, nextTick } from 'vue'
import { mount, flushPromises } from '@vue/test-utils'
import ElementPlus, { ElTable } from 'element-plus'
import QueryTable from '../QueryTable.vue'

const mountTable = (options = {}) => {
  const fetch =
    options.fetch ||
    vi.fn().mockResolvedValue({ list: [{ id: 1, name: '节点A' }], total: 1 })
  const query = options.query || reactive({ keyword: '', status: '' })
  const wrapper = mount(QueryTable, {
    props: {
      columns: options.columns || [{ prop: 'name', label: '名称' }],
      fetch,
      query,
      ...(options.props || {})
    },
    slots: options.slots,
    global: { plugins: [ElementPlus] }
  })
  return { wrapper, fetch, query }
}

describe('QueryTable', () => {
  it('首次加载把查询条件与默认分页传给 fetch，空字符串参数被剔除', async () => {
    const { wrapper, fetch } = mountTable()
    await flushPromises()
    expect(fetch).toHaveBeenCalledWith({ pageNum: 1, pageSize: 20 })
    expect(wrapper.text()).toContain('节点A')
  })

  it('search 回到第 1 页、reload 保持当前页、reset 恢复 query 初值', async () => {
    const { wrapper, fetch, query } = mountTable()
    await flushPromises()
    const pagination = wrapper.findComponent({ name: 'ElPagination' })
    pagination.vm.$emit('current-change', 2)
    await flushPromises()
    expect(fetch).toHaveBeenLastCalledWith({ pageNum: 2, pageSize: 20 })

    query.keyword = 'abc'
    wrapper.vm.reload()
    await flushPromises()
    expect(fetch).toHaveBeenLastCalledWith({ keyword: 'abc', pageNum: 2, pageSize: 20 })

    wrapper.vm.search()
    await flushPromises()
    expect(fetch).toHaveBeenLastCalledWith({ keyword: 'abc', pageNum: 1, pageSize: 20 })

    wrapper.vm.reset()
    await flushPromises()
    expect(query.keyword).toBe('')
    expect(fetch).toHaveBeenLastCalledWith({ pageNum: 1, pageSize: 20 })

    pagination.vm.$emit('size-change', 50)
    await flushPromises()
    expect(fetch).toHaveBeenLastCalledWith({ pageNum: 1, pageSize: 50 })
  })

  it('支持自定义列插槽与 formatter', async () => {
    const fetch = vi.fn().mockResolvedValue({
      list: [{ id: 1, name: '节点A', status: 'OK' }],
      total: 1
    })
    const { wrapper } = mountTable({
      fetch,
      columns: [
        { prop: 'name', label: '名称' },
        { prop: 'status', label: '状态', formatter: (value) => `状态:${value}` }
      ],
      slots: {
        name: (slotProps) => h('b', { class: 'name-slot' }, slotProps.row.name)
      }
    })
    await flushPromises()
    expect(wrapper.find('.el-table__body .name-slot').text()).toBe('节点A')
    expect(wrapper.text()).toContain('状态:OK')
  })

  it('勾选行通过事件与工具栏插槽暴露', async () => {
    const { wrapper } = mountTable({
      props: { selectable: true },
      slots: {
        toolbar: (slotProps) =>
          h('div', { class: 'toolbar-probe' }, String(slotProps.selectedRows.length))
      }
    })
    await flushPromises()
    wrapper.findComponent(ElTable).vm.$emit('selection-change', [{ id: 1, name: '节点A' }])
    await nextTick()
    expect(wrapper.emitted('selection-change')[0][0]).toHaveLength(1)
    expect(wrapper.find('.toolbar-probe').text()).toBe('1')
  })

  it('渲染 header 与 search 插槽，embedded 时不渲染 ContentCard', async () => {
    const { wrapper } = mountTable({
      props: { embedded: true },
      slots: {
        header: () => h('div', { class: 'qt-header-probe' }, 'tabs'),
        search: (slotProps) =>
          h('div', { class: 'qt-search-probe' }, String(slotProps.query.keyword))
      }
    })
    await flushPromises()
    expect(wrapper.find('.content-card').exists()).toBe(false)
    expect(wrapper.find('.qt-header-probe').exists()).toBe(true)
    expect(wrapper.find('.qt-search-probe').exists()).toBe(true)
    expect(wrapper.text()).toContain('重置')
    expect(wrapper.text()).toContain('查询')
  })

  it('列配置 mono 时单元格使用等宽字体 class', async () => {
    const fetch = vi.fn().mockResolvedValue({ list: [{ id: 1, ip: '10.0.0.1' }], total: 1 })
    const { wrapper } = mountTable({
      fetch,
      columns: [{ prop: 'ip', label: 'IP', mono: true }]
    })
    await flushPromises()
    expect(wrapper.find('.el-table__body .od-mono-col').exists()).toBe(true)
  })

  it('默认模式渲染 ContentCard 外层', async () => {
    const { wrapper } = mountTable()
    await flushPromises()
    expect(wrapper.find('.content-card').exists()).toBe(true)
  })

  it('fetch 失败时loading 恢复、行清空且无未处理拒绝', async () => {
    const fetch = vi.fn().mockRejectedValueOnce(new Error('boom'))
    const { wrapper } = mountTable({ fetch })
    await flushPromises()
    await nextTick()
    expect(wrapper.text()).not.toContain('节点A')
    expect(wrapper.vm.$.setupState.loading).toBe(false)
  })

  it('慢请求晚到不覆盖新结果', async () => {
    let resolveFirst
    const first = new Promise((resolve) => {
      resolveFirst = resolve
    })
    const fetch = vi
      .fn()
      .mockReturnValueOnce(first)
      .mockResolvedValueOnce({ list: [{ id: 2, name: '新节点' }], total: 1 })
    const { wrapper } = mountTable({ fetch })
    wrapper.vm.search()
    await flushPromises()
    expect(wrapper.text()).toContain('新节点')
    resolveFirst({ list: [{ id: 1, name: '旧节点' }], total: 1 })
    await flushPromises()
    expect(wrapper.text()).toContain('新节点')
    expect(wrapper.text()).not.toContain('旧节点')
  })
})
