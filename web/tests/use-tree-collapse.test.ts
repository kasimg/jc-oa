import { describe, expect, it } from 'vitest'
import { useTreeCollapse } from '@/composables/useTreeCollapse'

describe('useTreeCollapse', () => {
  it('默认全部展开，切换后变为折叠并可再次展开', () => {
    const tree = useTreeCollapse()
    expect(tree.isCollapsed('a')).toBe(false)

    tree.toggle('a')
    expect(tree.isCollapsed('a')).toBe(true)

    tree.toggle('a')
    expect(tree.isCollapsed('a')).toBe(false)
  })

  it('expand 可展开已折叠节点，对未折叠节点无副作用', () => {
    const tree = useTreeCollapse()
    tree.toggle('root')
    tree.toggle('child')
    expect(tree.isCollapsed('root')).toBe(true)
    expect(tree.isCollapsed('child')).toBe(true)

    tree.expand('root')
    expect(tree.isCollapsed('root')).toBe(false)
    expect(tree.isCollapsed('child')).toBe(true)

    tree.expand('missing')
    expect(tree.isCollapsed('missing')).toBe(false)
  })
})
