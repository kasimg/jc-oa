// PF1 权限功能点树过滤单源 (data 层纯函数, 2026-10-19): 组件接线在 PF2/PF3, 本测只钉纯函数语义。
// 树形样本用测试自带夹具 (原站 2026-09-21 快照) 不凭空造假树; 锚点节点取自夹具原文
// (grp:G1 主业务 → menu:projects 项目管理 → page:project 项目详情 → act:project.price 维护计价配置)。
// 夹具不再由 src 出厂携带 (2026-10-21): PERM_TREE 出厂恒空, 本测用例前自行注入。
import { beforeEach, describe, expect, it } from 'vitest'
import type { PermNode } from '@/data/perm-tree'
import { PERM_TREE, collapsedNodes, filterPermTree, permIndex, visibleRows } from '@/data/perm-tree'
import { PERM_TREE_SEED } from './fixtures/perm-tree.seed'

function countNodes(nodes: PermNode[]): number {
  return nodes.reduce((sum, n) => sum + 1 + countNodes(n.children ?? []), 0)
}

function mustFind(k: string): PermNode {
  const walk = (nodes: PermNode[]): PermNode | undefined => {
    for (const n of nodes) {
      if (n.k === k) return n
      const deep = walk(n.children ?? [])
      if (deep) return deep
    }
    return undefined
  }
  const hit = walk(PERM_TREE_SEED)
  if (!hit) throw new Error(`seed 缺锚点节点 ${k}`)
  return hit
}

const TOTAL = countNodes(PERM_TREE_SEED)

describe('权限功能点树过滤单源 (PF1)', () => {
  beforeEach(() => {
    PERM_TREE.splice(0, PERM_TREE.length, ...PERM_TREE_SEED)
    collapsedNodes.clear()
  })

  it('空输入 = 全命中: matched 收全节点, expand 空集', () => {
    const r = filterPermTree('', '')
    expect(r.matched.size).toBe(TOTAL)
    expect(r.matched.has('grp:G1')).toBe(true)
    expect(r.matched.has('act:project.price')).toBe(true)
    expect(r.expand.size).toBe(0)
  })

  it('纯空白输入 trim 后同空输入 = 全命中', () => {
    expect(filterPermTree('  ', '').matched.size).toBe(TOTAL)
  })

  it('中文关键字命中 t: 「计价配置」全树唯一, expand 带完整父链', () => {
    const r = filterPermTree('计价配置', '')
    expect([...r.matched]).toEqual(['act:project.price'])
    // 四级链 grp→menu→page→act: 祖先三层进 expand, act 自身只在 matched
    expect(r.expand.has('grp:G1')).toBe(true)
    expect(r.expand.has('menu:projects')).toBe(true)
    expect(r.expand.has('page:project')).toBe(true)
    expect(r.expand.has('act:project.price')).toBe(false)
  })

  it('命中 k 且大小写不敏感: CUSTOMER 命中全部 k 含 customer 的节点', () => {
    const r = filterPermTree('CUSTOMER', '')
    // seed 里 k 含 customer 的恰好 4 键, t 全中文不掺假
    expect([...r.matched].sort()).toEqual(['act:customer.edit', 'menu:customers', 'page:customer', 'page:customers'])
  })

  it('grp 过滤只出该组: 「财务」= grp:G2 子树全量, 不混他组', () => {
    const r = filterPermTree('', '财务')
    const g2 = mustFind('grp:G2')
    expect(r.matched.size).toBe(countNodes([g2]))
    expect(r.matched.has('grp:G2')).toBe(true)
    expect(r.matched.has('grp:G1')).toBe(false)
    expect(r.matched.has('menu:projects')).toBe(false)
    // 命中父链不跨组: expand ⊆ matched
    for (const k of r.expand) expect(r.matched.has(k)).toBe(true)
  })

  it('query + grp AND 组合: 「计价配置」在主业务 1 命中, 换财务组 0 命中', () => {
    expect([...filterPermTree('计价配置', '主业务').matched]).toEqual(['act:project.price'])
    const none = filterPermTree('计价配置', '财务')
    expect(none.matched.size).toBe(0)
    expect(none.expand.size).toBe(0)
  })

  it('不存在的关键字 = 双空集', () => {
    const r = filterPermTree('不存在的关键字xyz', '')
    expect(r.matched.size).toBe(0)
    expect(r.expand.size).toBe(0)
  })

  it('visibleRows: 保持原拍平顺序, 只含命中 + 祖先链, depth 原样', () => {
    const idx = permIndex()
    const vis = visibleRows(idx.rows, filterPermTree('计价配置', ''))
    expect(vis.map((x) => x.node.k)).toEqual(['grp:G1', 'menu:projects', 'page:project', 'act:project.price'])
    expect(vis[3]?.depth).toBe(3)
  })

  it('visibleRows + 全命中 = 原样 rows', () => {
    const idx = permIndex()
    expect(visibleRows(idx.rows, filterPermTree('', ''))).toEqual(idx.rows)
  })

  it('过滤不读写 collapsedNodes: 折叠集原样保留', () => {
    collapsedNodes.add('menu:projects')
    filterPermTree('计价配置', '')
    filterPermTree('', '')
    expect(collapsedNodes.size).toBe(1)
    expect(collapsedNodes.has('menu:projects')).toBe(true)
  })
})
