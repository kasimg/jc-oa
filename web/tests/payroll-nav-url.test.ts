// 薪酬导航地址解析 (薪酬菜单重组 刀3 切片1) — 逐行钉计划档 §3.1 例子表:
// 「读 query → 合法化 → 默认落点」是纯函数 (data/payrollNav.resolveNav), 表格每一行一条断言。
// 另外钉分组表本身 (5 个一级签 / 10 个二级签, 钦定不加不减; 薪资组签退役后复建「薪资设置」新点) —— 分组被改错时最先在这里红。
import { describe, expect, it } from 'vitest'
import { DEFAULT_NAV, PAYROLL_TABS, resolveNav, subsOf } from '@/data/payrollNav'

describe('薪酬导航分组表 (计划档 §二 钦定: 5 个一级签 / 10 个二级签)', () => {
  it('一级签顺序与标题照钦定表', () => {
    expect(PAYROLL_TABS.map((t) => `${t.key}=${t.label}`)).toEqual([
      'config=薪资配置',
      'monthly=计薪与发放',
      'slip=电子工资条',
      'report=报表分析',
      'oplog=操作记录',
    ])
  })

  it('二级签分组照钦定表 (二级共 10 个, 最多一层)', () => {
    expect(PAYROLL_TABS.map((t) => [t.key, t.subs.map((s) => `${s.key}=${s.label}`)])).toEqual([
      ['config', ['items=薪资项目', 'templates=计薪模板', 'settings=薪资设置', 'archives=薪资档案']],
      ['monthly', ['monthly=月度计薪单', 'pay=工资发放', 'settlements=离职结算']],
      ['slip', ['batches=发放记录', 'feedbacks=反馈记录', 'stats=发放统计']],
      ['report', []],
      ['oplog', []],
    ])
  })

  it('默认落点 = 薪资配置 → 薪资项目, 且与首个一级签/首个二级签一致', () => {
    expect(DEFAULT_NAV).toEqual({ tab: 'config', sub: 'items' })
    expect(PAYROLL_TABS[0].key).toBe(DEFAULT_NAV.tab)
    expect(subsOf('config')[0].key).toBe(DEFAULT_NAV.sub)
  })
})

describe('resolveNav — 计划档 §3.1 例子表逐行', () => {
  it('/payroll (无参) 落到薪资配置 → 薪资项目', () => {
    expect(resolveNav({})).toEqual({ tab: 'config', sub: 'items' })
  })

  it('?tab=pay&sub=pay 落到计薪与发放 → 工资发放 (计划档按旧扁平键写; 旧键 pay 等价于新 monthly+pay)', () => {
    // 计划档原例子用旧页签键地址栏值; 新分组下同一语义 = tab=monthly&sub=pay。
    // 旧键识别保留在 resolveNav 的别名表里, 分享出去的旧链接照样落在同一处。
    expect(resolveNav({ tab: 'pay', sub: 'pay' })).toEqual({ tab: 'monthly', sub: 'pay' })
  })

  it('?tab=monthly&sub=pay 落到计薪与发放 → 工资发放', () => {
    expect(resolveNav({ tab: 'monthly', sub: 'pay' })).toEqual({ tab: 'monthly', sub: 'pay' })
  })

  it('?tab=config&sub=shelves (不存在的二级签) 落到薪资配置首个二级签', () => {
    expect(resolveNav({ tab: 'config', sub: 'shelves' })).toEqual({ tab: 'config', sub: 'items' })
  })

  it('?tab=config&sub=settings 落到新增的薪资设置签', () => {
    expect(resolveNav({ tab: 'config', sub: 'settings' })).toEqual({ tab: 'config', sub: 'settings' })
  })

  it('?tab=ghost (不存在的一级签) 落默认, 不白屏不报错', () => {
    expect(resolveNav({ tab: 'ghost' })).toEqual({ tab: 'config', sub: 'items' })
  })

  it('?tab=report&sub=anything 落到报表分析且 sub 为空 (该签无二级签)', () => {
    expect(resolveNav({ tab: 'report', sub: 'anything' })).toEqual({ tab: 'report', sub: '' })
  })

  it('?tab=config&sub=batches (二级签属于别的一级签) 落到薪资配置首个二级签', () => {
    expect(resolveNav({ tab: 'config', sub: 'batches' })).toEqual({ tab: 'config', sub: 'items' })
  })
})

describe('resolveNav — 边界形态', () => {
  it('合法一级签但缺 sub → 该签首个二级签', () => {
    expect(resolveNav({ tab: 'slip' })).toEqual({ tab: 'slip', sub: 'batches' })
  })

  it('重复 query 参数取首个字符串; 空串/数组空/null 一律折默认', () => {
    expect(resolveNav({ tab: ['slip', 'config'], sub: ['stats', 'batches'] })).toEqual({ tab: 'slip', sub: 'stats' })
    expect(resolveNav({ tab: '', sub: '' })).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveNav({ tab: [], sub: [] })).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveNav({ tab: null, sub: null })).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveNav({ tab: undefined, sub: undefined })).toEqual({ tab: 'config', sub: 'items' })
  })

  it('旧扁平键别名各自折到新落点 (改造前分享出去的地址仍可读)', () => {
    expect(resolveNav({ tab: 'items' })).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveNav({ tab: 'templates' })).toEqual({ tab: 'config', sub: 'templates' })
    // 薪资组签退役后本刀复建「薪资设置」: 旧 ?tab=groups 分享链接改指新签
    expect(resolveNav({ tab: 'groups' })).toEqual({ tab: 'config', sub: 'settings' })
    // 不专门兼容 ?tab=config&sub=groups —— 该值走规则④落首个二级签
    expect(resolveNav({ tab: 'config', sub: 'groups' })).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveNav({ tab: 'archive' })).toEqual({ tab: 'config', sub: 'archives' })
    // 设置签退役 (设置精简刀B): 旧 ?tab=settings 兜底转发默认签
    expect(resolveNav({ tab: 'settings' })).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveNav({ tab: 'oplog' })).toEqual({ tab: 'oplog', sub: '' })
  })

  it('新键优先于别名, sub 与一级签不配套时按「落该签首个二级签」处理', () => {
    // tab=monthly 既是新一级键也在旧别名表里; 带对得上的 sub 照收
    expect(resolveNav({ tab: 'monthly', sub: 'settlements' })).toEqual({ tab: 'monthly', sub: 'settlements' })
    // 别名兜底只在该别名与最终一级签同源时生效, 否则落首个
    expect(resolveNav({ tab: 'archive', sub: 'stops' })).toEqual({ tab: 'config', sub: 'archives' })
  })

  it('subsOf 对任意一级签都给数组 (非法键给空), 调用方不必判空', () => {
    for (const t of PAYROLL_TABS) expect(Array.isArray(subsOf(t.key))).toBe(true)
    expect(subsOf('report')).toEqual([])
    expect(subsOf('oplog')).toEqual([])
  })
})
