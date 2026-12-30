// M2 种子/权限收口钉 (菜单合一的 server 侧): mock 轨与 server seed 同口径对齐 M1 终态 (单菜单)。
// 钉两件事: ① 死键 (menu:system/page:system/act:workflow/act:field) 双端种子清零
//           ② 活点 (dict/channel/tag) 并入 page:sysadmin 名下, server seed 同形状 (jsonb 载体+1213-1215 挂 1219)。
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { PERM_TREE_SEED } from './fixtures/perm-tree.seed'
import { SYS_ROLES_SEED } from './fixtures/sysadmin.seed'

const root = join(fileURLToPath(import.meta.url), '..', '..')
const srcOf = (p: string): string => readFileSync(join(root, p), 'utf8')

const DEAD = ['menu:system', 'page:system', 'act:workflow', 'act:field']

const flatKeys = (nodes: { k: string, children?: unknown[] }[]): string[] =>
  nodes.flatMap((n) => [n.k, ...flatKeys((n.children ?? []) as { k: string, children?: unknown[] }[])])

describe('M2 · 种子一致 (菜单合一 server 侧)', () => {
  it('mock 权限树/角色点集/server auth.sql 死键全零', () => {
    const tree = flatKeys(PERM_TREE_SEED)
    for (const dead of DEAD) {
      expect(tree).not.toContain(dead)
      expect(SYS_ROLES_SEED.every((r) => !r.points.includes(dead))).toBe(true)
      expect(srcOf('../server/db/seed/auth.sql')).not.toContain(`'${dead}'`)
    }
  })

  it('活点并入单菜单: page:sysadmin 名下 dict/channel/tag + 账号权限四点, menu:system 节点不在场', () => {
    const g3 = PERM_TREE_SEED.find((g) => g.k === 'grp:G3')
    const menus = (g3?.children ?? []).map((m) => m.k)
    expect(menus).toEqual(['menu:messages', 'menu:sysadmin'])
    const page = g3?.children?.find((m) => m.k === 'menu:sysadmin')?.children?.find((p) => p.k === 'page:sysadmin')
    expect(page?.children?.map((a) => a.k)).toEqual(
      ['act:dict', 'act:channel', 'act:tag', 'act:user.manage', 'act:role', 'act:menu.edit', 'act:wecom.config'],
    )
  })

  it('server seed 同形状: 1213-1215 挂 1219, 退役行不在种', () => {
    const seed = srcOf('../server/db/seed/auth.sql')
    expect(seed).toContain("(1213, 1219, '字典管理'")
    expect(seed).toContain("(1214, 1219, '渠道管理'")
    expect(seed).toContain("(1215, 1219, '标签管理'")
    for (const id of [1211, 1212, 1216, 1217]) {
      expect(seed).not.toContain(`(${id}, 1`)
      expect(seed).not.toContain(`(1, ${id})`)
    }
  })
})
