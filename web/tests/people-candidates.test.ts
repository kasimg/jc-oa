// F69 表单侧的三组多人候选单测 (0924-01 负责人/商务负责人 + 0925-01 项目助理)
// 依据 docs/sync/diff-R12-project-domain.md §1.2; 口径信源 SRC web/src/components/ProjectForm.vue:86-115
// (原站判据来自服务端 directory 的 canBePm / roleName; UI1 起负责人池 = directory 全员,
//  UI5 起客户商务负责人同口径; 2026-11-06 项目助理也换 directory 真台账 —— 角色码/角色名
//  代理判据不变, 断言盯的是「代理别走偏」)
// 2026-11-07 人员入口统一刀: pm/custBiz 两池从 directory 全员收窄为 PERSON_ACCOUNTS
// (personSource 账号域 = 绑定且启用的在册真人); assistantOptions 仍吃 directory。
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { assistantOptions, bizOptions, custBizOptions, personIdOptions, pmOptions } from '@/biz/people'
import { DIRECTORY, type DirectoryRow } from '@/data/directory'
import { PERSON_ACCOUNTS, type PersonCandidateRow } from '@/data/personSource'
import type { Customer } from '@/data/customers'

const cust = (over: Partial<Customer>): Customer => ({
  id: 'C1', name: '客户甲', short: '甲', code: 'J1', industry: '', status: '启用',
  bizOwners: [], ...over,
} as Customer)

// UI1: 真轨目录由 bootstrap 换水, 测试直接灌 DIRECTORY (林川不在旧 8 人 mock 名单里 = 全员口径的钉子)
const DIR_ROWS: DirectoryRow[] = [
  { username: 'admin', displayName: '管理员', role: 'admin', roleName: '管理员' },
  { username: 'demo_pm1', displayName: '演示经理甲', role: 'pm', roleName: '项目负责人' },
  { username: 'gaoming', displayName: '高明', role: 'bdirector', roleName: '商务总监' },
  { username: 'linchuan', displayName: '林川', role: 'pm', roleName: '项目负责人' },
]
DIRECTORY.splice(0, DIRECTORY.length, ...DIR_ROWS)

// 2026-11-07: pm/custBiz 池吃 PERSON_ACCOUNTS, 直接灌账号域台账定值 (目录照旧灌水 ——
// labelOf 的角色后缀仍按 displayName==nickname 查目录)。管理员未绑定账号 → 不进账号域 = 收紧钉子。
const accRow = (employeeId: string, userId: string, nickname: string): PersonCandidateRow => ({
  employeeId, empName: nickname, departmentId: '9', departmentName: '技术部',
  userId, nickname, workStatus: 2, jobPositionId: '', jobPositionName: '',
})
const ACC_ROWS: PersonCandidateRow[] = [
  accRow('2', '102', '演示经理甲'),
  accRow('3', '103', '高明'),
  accRow('4', '104', '林川'),
]
PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length, ...ACC_ROWS)

describe('pmOptions — 项目负责人候选', () => {
  it('池 = PERSON_ACCOUNTS 在册真人 (2026-11-07 收紧: 未绑定的 admin 出局), 标签带角色后缀 (光看名字分不出谁是谁)', () => {
    const opts = pmOptions()
    expect(opts.map((o) => o.v)).toEqual(ACC_ROWS.map((r) => r.nickname))
    expect(opts.find((o) => o.v === '管理员')).toBeUndefined()
    expect(opts.find((o) => o.v === '林川')?.t).toBe('林川（项目负责人）')
  })

  it('keep 把不在池里的原值补在队首 (编辑态不许一保存就悄悄摘掉负责人)', () => {
    const opts = pmOptions(['老周', '管理员'])
    expect(opts[0]).toEqual({ v: '老周', t: '老周', name: '老周', detail: '老周' })
    // keep 里已在池中的不重复出现; admin 已出局但 keep 照兜 (显式值, 不悄悄摘)
    expect(opts.map((o) => o.v)).toContain('管理员')
    expect(opts.filter((o) => o.v === '管理员')).toHaveLength(1)
  })
})

describe('personIdOptions — 按账号 id 键的人员候选 (2026-12-15 公司资料分配)', () => {
  it('池/标签与 pmOptions 同源, 但值 = userId (分配落库认 id, 同名同姓不串)', () => {
    const opts = personIdOptions()
    expect(opts.map((o) => o.v)).toEqual(ACC_ROWS.map((r) => r.userId))
    expect(opts.find((o) => o.v === '104')?.t).toBe('林川（项目负责人）')
  })

  it('keep 兜住不在池里的原 id (停用/离职不悄悄摘), 标签退化「用户 #id」, 去重不重复出现', () => {
    const opts = personIdOptions(['999', '102', '999'])
    expect(opts[0]).toEqual({ v: '999', t: '用户 #999', name: '用户 #999', detail: '用户 #999' })
    expect(opts.filter((o) => o.v === '999')).toHaveLength(1)
    expect(opts.filter((o) => o.v === '102')).toHaveLength(1)
    expect(opts).toHaveLength(ACC_ROWS.length + 1)
  })
})

describe('custBizOptions — 客户商务负责人候选 (UI5 放开全员可选)', () => {
  it('池 = PERSON_ACCOUNTS 在册真人 (含不持商务审批点的 pm), 标签带角色后缀', () => {
    const opts = custBizOptions()
    expect(opts.map((o) => o.v)).toEqual(ACC_ROWS.map((r) => r.nickname))
    expect(opts.find((o) => o.v === '演示经理甲')?.t).toBe('演示经理甲（项目负责人）')
  })

  it('keep 兜住编辑态原值 (原值已不在池里也不许一保存就悄悄摘掉)', () => {
    const opts = custBizOptions(['已调岗'])
    expect(opts[0]).toEqual({ v: '已调岗', t: '已调岗', name: '已调岗', detail: '已调岗' })
    expect(opts).toHaveLength(ACC_ROWS.length + 1)
  })
})

describe('bizOptions — 项目商务负责人候选 = 所选客户的商务负责人', () => {
  it('没选客户 / 客户没配人 → 空 (要先去客户管理补人, 不是在项目上随手指一个)', () => {
    expect(bizOptions(null)).toEqual([])
    expect(bizOptions(cust({ bizOwners: [] }))).toEqual([])
  })

  it('取客户的 bizOwners、去重、按中文排', () => {
    const opts = bizOptions(cust({ bizOwners: ['高明', '李强', '高明'] }))
    expect(opts.map((o) => o.v)).toEqual(['高明', '李强'].sort((a, b) => a.localeCompare(b, 'zh')))
  })

  it('keep 只兜住客户后来撤掉的人', () => {
    const opts = bizOptions(cust({ bizOwners: ['李强'] }), ['王芳'])
    expect(opts.map((o) => o.v)).toEqual(['王芳', '李强'])
  })
})

describe('assistantOptions — 项目助理候选 (只列「项目助理」角色)', () => {
  // 2026-11-06 换源 directory: 按判据补三行目录行 (角色码 pa / 自定义角色名 / 显示名空),
  // push 只进首个 it (describe 体在收集期执行, 会污染上面三组全员池断言)
  const PA_ROWS: DirectoryRow[] = [
    { username: 'zhaolan', displayName: '赵岚', role: 'pa', roleName: '项目助理' },
    { username: 'sunxiao', displayName: '孙晓', role: 'pax', roleName: '项目助理' },
    { username: 'noname', displayName: '', role: 'pa', roleName: '项目助理' },
  ]

  it('认角色码 pa 或角色名「项目助理」, 显示名为空的账号进不了候选', () => {
    DIRECTORY.push(...PA_ROWS)
    const opts = assistantOptions()
    expect(opts.map((o) => o.v)).toEqual(['孙晓', '赵岚'])
    expect(opts.find((o) => o.v === '赵岚')?.t).toBe('赵岚（项目助理）')
  })

  it('keep 兜住编辑态原值, 标签仍带角色', () => {
    const opts = assistantOptions(['某助理'])
    expect(opts[0]).toEqual({ v: '某助理', t: '某助理', name: '某助理', detail: '某助理' })
  })
})

describe('人员候选四元组 (2026-12-31 多选显示统一刀)', () => {
  it('已选标签优先员工档案姓名, 显示名不同时详情补显示名/部门/岗位/账号; 同显示名不同 ID 仍按值区分', () => {
    const snapshot = PERSON_ACCOUNTS.slice()
    try {
      PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length,
        { ...accRow('e1', '201', '三哥'), empName: '张三', departmentName: '技术部', jobPositionName: '工程师' },
        { ...accRow('e2', '202', '三哥'), empName: '张三', departmentName: '行政部', jobPositionName: '主管' },
      )
      const byId = personIdOptions()
      expect(byId.map((o) => o.v)).toEqual(['201', '202'])
      expect(byId.map((o) => o.name)).toEqual(['张三', '张三'])
      expect(byId.map((o) => o.t)).toEqual(['三哥', '三哥'])
      expect(byId[0]?.detail).toContain('张三')
      expect(byId[0]?.detail).toContain('显示名 三哥')
      expect(byId[0]?.detail).toContain('技术部')
      expect(byId[0]?.detail).toContain('账号 #201')
      expect(byId[1]?.detail).toContain('行政部')
      expect(byId[1]?.detail).toContain('账号 #202')
      // 显示名同名的池按名称键不猜档案归属, 保持原显示名
      const named = pmOptions()
      expect(named.map((o) => o.v)).toEqual(['三哥'])
      expect(named[0]?.name).toBe('三哥')
    } finally {
      PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length, ...snapshot)
    }
  })
})
