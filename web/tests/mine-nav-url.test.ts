// 员工中心导航地址解析 (2026-11-15 员工中心优化 刀1; 2026-12-24 工作汇报迁出升个人中心一级菜单) — 逐行钉例子表:
// 「读 query → 合法化 → 默认落点」是纯函数 (data/mineNav.resolveMineNav), 表格每一行一条断言。
// 另外钉分组表本身 (一级 5 签 / 审批签 2 个二级签, 钦定不加不减, 2026-12-21 末位加接入密钥签) —— 分组被改错时最先在这里红。
// 照 tests/payroll-nav-url.test.ts 形状: 不起路由、不挂组件, 旧链接与新链接的落点全在纯函数层断死。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { DEFAULT_NAV, MINE_TABS, resolveMineNav } from '@/data/mineNav'

describe('员工中心分组表 (计划档 §二 钦定: 5 个一级签 / 审批 2 个二级签; 工作汇报 2026-12-24 迁出)', () => {
  it('一级签顺序与标题照钦定表 (末位接入密钥)', () => {
    expect(MINE_TABS.map((t) => `${t.key}=${t.label}`)).toEqual([
      'approval=审批',
      'attendance=考勤',
      'payslip=工资条',
      'asset=我的资产',
      'aikey=接入密钥',
    ])
  })

  it('审批签 2 个二级签, 其余四签都是空数组', () => {
    expect(MINE_TABS.map((t) => [t.key, t.subs.map((s) => `${s.key}=${s.label}`)])).toEqual([
      ['approval', ['todo=待我审批', 'mine=我发起的']],
      ['attendance', []],
      ['payslip', []],
      ['asset', []],
      ['aikey', []],
    ])
  })

  it('默认落点 = 审批 · 待我审批, 且与首个一级签/首个二级签一致', () => {
    expect(DEFAULT_NAV).toEqual({ tab: 'approval', sub: 'todo' })
    expect(MINE_TABS[0].key).toBe(DEFAULT_NAV.tab)
    expect(MINE_TABS[0].subs[0].key).toBe(DEFAULT_NAV.sub)
  })
})

describe('resolveMineNav — 计划档 §3.1 例子表逐行', () => {
  it('/mine (无参) 落到审批 · 待我审批', () => {
    expect(resolveMineNav({})).toEqual({ tab: 'approval', sub: 'todo' })
  })

  it('?tab=approval&sub=mine 落到我发起的 (原 /my-requests 的列表)', () => {
    expect(resolveMineNav({ tab: 'approval', sub: 'mine' })).toEqual({ tab: 'approval', sub: 'mine' })
  })

  it('/my-attendance 的落点 ?tab=attendance 落到考勤签, sub 为空', () => {
    expect(resolveMineNav({ tab: 'attendance' })).toEqual({ tab: 'attendance', sub: '' })
  })

  it('/my-payslip 的落点 ?tab=payslip 落到工资条签, sub 为空', () => {
    expect(resolveMineNav({ tab: 'payslip' })).toEqual({ tab: 'payslip', sub: '' })
  })

  it('?tab=aikey 直达接入密钥签 (无二级签), sub 为空', () => {
    expect(resolveMineNav({ tab: 'aikey' })).toEqual({ tab: 'aikey', sub: '' })
  })

  it('?tab=aikey&sub=mine 忽略遗留 sub (该签无二级签)', () => {
    expect(resolveMineNav({ tab: 'aikey', sub: 'mine' })).toEqual({ tab: 'aikey', sub: '' })
  })

  it('?tab=ghost (不存在的一级签) 落默认, 不白屏不报错', () => {
    expect(resolveMineNav({ tab: 'ghost' })).toEqual({ tab: 'approval', sub: 'todo' })
  })

  it('?tab=attendance&sub=mine 忽略遗留 sub (该签无二级签), 不跟着漂回审批二级签', () => {
    expect(resolveMineNav({ tab: 'attendance', sub: 'mine' })).toEqual({ tab: 'attendance', sub: '' })
  })

  it('?tab=workreport (已迁出员工中心): 纯函数按不存在的一级签落默认 {approval, todo}', () => {
    expect(resolveMineNav({ tab: 'workreport', sub: 'received' })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: 'workreport', sub: 'stats' })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: 'workreport', sub: 'bogus' })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: 'workreport' })).toEqual({ tab: 'approval', sub: 'todo' })
  })

  it('?tab=attendance&sub=stats 抹掉 sub (stats 不是任何签的二级签, 不跨签漂回来)', () => {
    expect(resolveMineNav({ tab: 'attendance', sub: 'stats' })).toEqual({ tab: 'attendance', sub: '' })
    expect(resolveMineNav({ tab: 'approval', sub: 'stats' })).toEqual({ tab: 'approval', sub: 'todo' })
  })

  it('?tab=approval&sub=ghost (不存在的二级签) 落待我审批', () => {
    expect(resolveMineNav({ tab: 'approval', sub: 'ghost' })).toEqual({ tab: 'approval', sub: 'todo' })
  })

  it('合法一级签但缺 sub → 审批签落待我审批', () => {
    expect(resolveMineNav({ tab: 'approval' })).toEqual({ tab: 'approval', sub: 'todo' })
  })
})

describe('resolveMineNav — 边界形态', () => {
  it('重复 query 参数取首个字符串; 空串/数组空/null 一律折默认', () => {
    expect(resolveMineNav({ tab: ['payslip', 'approval'], sub: ['mine', 'todo'] })).toEqual({ tab: 'payslip', sub: '' })
    expect(resolveMineNav({ tab: '', sub: '' })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: [], sub: [] })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: null, sub: null })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: undefined, sub: undefined })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: [null, 'asset'], sub: [null, 'mine'] })).toEqual({ tab: 'approval', sub: 'todo' })
  })

  it('旧扁平键不认别名: 老页签键 requests/todo 落默认 (它们从没进过地址栏)', () => {
    expect(resolveMineNav({ tab: 'requests' })).toEqual({ tab: 'approval', sub: 'todo' })
    expect(resolveMineNav({ tab: 'todo' })).toEqual({ tab: 'approval', sub: 'todo' })
  })
})

describe('工资条面板区块标题退役 (刀1 切片1: 页签名已表意, 区块标题属 HR 动作视角词语)', () => {
  it('MyPayslipPanel.vue 不再含「发放工资条」文案 (数据层键名与读面错误文案不动)', () => {
    const src = readFileSync(join(process.cwd(), 'src/components/MyPayslipPanel.vue'), 'utf8')
    expect(src).not.toContain('发放工资条')
  })
})
