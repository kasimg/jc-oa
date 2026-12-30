// 基地挂接候选与成员收窄 (基地优化 A) — baseDeptOptions / baseDeptSubtree 纯派生。
// 口径: 只出边界类型 (分支5/子6/分7) 节点; 已被其他基地占用的节点剔除 (= 后端 BASE-1004 一对一
// 闸的前端预筛), keepId 命中时保留本行现挂; 基地未挂接/部门查无 = 子树 null (= 成员候选不过滤)。
import { beforeEach, describe, expect, it } from 'vitest'
import { BASE_DEPT_CATEGORIES, BASE_ROWS, baseDeptOptions, baseDeptSubtree } from '@/data/base'
import { ORG_DEPT_TREE } from '@/data/org'
import type { OrgDeptNode } from '@/data/org'
import type { BaseRow } from '@/data/base'

function dept(id: string, name: string, category: number, children: OrgDeptNode[] = []): OrgDeptNode {
  return {
    id, parentId: '', name, serialNo: id, code: id, category, categoryName: '', status: 2, statusText: '',
    shortName: '', ability: '', description: '', remark: '', isVirtual: false, openDate: '',
    leaderName: '', branchLeaderName: '', sort: 0, childCount: children.length, children,
  }
}

function base(id: string, deptId: string): BaseRow {
  return { id, deptId, code: `BASE-${id}`, baseName: `基地${id}`, status: 1, statusText: '启用', remark: '', runningTasks: 0 }
}

beforeEach(() => {
  ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length,
    dept('9', '镇江保密区', 7, [
      dept('91', '镇江一部门', 2),
    ]),
    dept('10', '常州子公司', 6),
    dept('11', '总部', 2, [dept('12', '杭州分公司', 7)]))
  BASE_ROWS.splice(0, BASE_ROWS.length, base('110', '9'), base('112', '10'))
})

describe('baseDeptOptions: 边界类型 + 已占剔除', () => {
  it('只出 5/6/7 类型节点, 已挂基地的节点剔除', () => {
    const opts = baseDeptOptions()
    expect(opts.map((o) => o.v)).toEqual(['12'])
    expect(BASE_DEPT_CATEGORIES).toEqual([5, 6, 7])
  })

  it('keepId = 本行现挂节点时保留 (编辑原地可回显)', () => {
    expect(baseDeptOptions('9').map((o) => o.v)).toEqual(['9', '12'])
  })

  it('✗ 非边界类型节点永不出现在候选里 (普通部门 2 类)', () => {
    const ids = baseDeptOptions('9').map((o) => o.v)
    expect(ids).not.toContain('11')
    expect(ids).not.toContain('91')
  })
})

describe('baseDeptSubtree: 成员候选收窄面', () => {
  it('挂接边界节点 → 整支子树 (含普通子部门)', () => {
    expect([...(baseDeptSubtree('110') ?? [])].sort()).toEqual(['9', '91'])
  })

  it('✗ 存量未挂接基地 → null (= 不筛, 不是空集)', () => {
    BASE_ROWS.push(base('999', ''))
    expect(baseDeptSubtree('999')).toBeNull()
  })

  it('✗ 基地行不存在 / 部门查无 → null (退化不过滤, 不得变成一个都选不了)', () => {
    expect(baseDeptSubtree('nope')).toBeNull()
    BASE_ROWS.push(base('998', '404'))
    expect(baseDeptSubtree('998')).toBeNull()
  })
})
