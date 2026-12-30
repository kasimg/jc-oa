import { describe, expect, it } from 'vitest'
import { HIDDEN_PAGES, MENU_GROUPS, flattenMenuGroups } from '@/menus'

const NAMES = flattenMenuGroups().map((x) => x.item.name)

describe('菜单数据', () => {
  it('侧边栏 6 组 42 项 (2026-12-29 任务量填报 +1; 2026-12-28 基地经营 +1; 2026-12-25 工作汇报升个人中心一级菜单 +1; 历史计价台账 +1; 独立询报价记录 +1; 对账异常中心 +1; 2026-12-24 项目月度对账台账 +1; 业务时间线 +1; 2026-12-23 保密区薪酬管理自财务组挪入人力资源管理中心; 2026-12-21 保密区 +1; 2026-12-16 公司资料树 +1; 需求管理 2026-11-19 +1)', () => {
    expect(MENU_GROUPS.length).toBe(6)
    expect(NAMES.length).toBe(42)
    expect(MENU_GROUPS.map((g) => g.title)).toEqual(
      ['个人中心', '主业务', '财务', '行政', '人力资源管理中心', '系统'],
    )
  })
  it('个人中心 6 项置顶: 员工中心/工作汇报/任务量填报/消息中心/任务中心/需求管理', () => {
    const mine = MENU_GROUPS.find((g) => g.title === '个人中心')
    if (!mine) throw new Error('测试前置不满足: 菜单里没有「个人中心」组')
    expect(mine.items.map((i) => i.name)).toEqual(['mine', 'workreport', 'base-daily', 'messages', 'task', 'demand'])
  })
  it('人力资源管理中心 10 项定序: 四个页签容器 (org/personnel/attendance/stats) + 五个直页 + 保密区薪酬管理挪入组末 (2026-12-23)', () => {
    const center = MENU_GROUPS.find((g) => g.title === '人力资源管理中心')
    if (!center) throw new Error('测试前置不满足: 菜单里没有「人力资源管理中心」组')
    expect(center.items.map((i) => i.name)).toEqual([
      'org', 'personnel', 'attendance', 'recruitment',
      'approval', 'stats', 'econtract', 'social', 'adminasset',
      'payroll-confidential',
    ])
  })
  it('企微骨架占位项一个不进侧边栏 (2026-10-26 连根退役, 全部以本仓交付页为准)', () => {
    for (const ghost of ['personnelhome', 'personnelstats', 'personnelreport', 'personnelfields', 'personnelreminder']) {
      expect(NAMES).not.toContain(ghost)
    }
  })

  it('甲方停用过的入口一个都不收录, 对应功能不做 (2026-10-02 裁决)', () => {
    for (const cut of [
      'contracts', 'bank', 'rd', 'flowform', 'flowagent', 'flowtpl', 'hrdoc', 'kb',
      'adminres', 'adminstock', 'adminseal', 'adminvisit',
      'vouchers', 'acctperiod', 'acctbase', 'finanalysis',
      'exam', 'hr', 'hrtodo', 'attend', 'pay', 'hrhire', 'hrtrain', 'hrperf',
    ]) {
      expect(NAMES).not.toContain(cut)
    }
  })

  it('隐藏页: 三页历史实页 (人事独有页已随重组升为中心页签子页, 不再隐藏)', () => {
    expect(HIDDEN_PAGES.map((h) => h.item.name)).toEqual(['contracts', 'bank'])
    // 隐藏页不得同时出现在侧边栏
    for (const h of HIDDEN_PAGES) expect(NAMES).not.toContain(h.item.name)
  })

  it('路由 path 无重复 (侧边栏 + 隐藏页全量; 按 item.path 实值判, 不吃 name 推导)', () => {
    const paths = [...flattenMenuGroups().map((x) => x.item.path), ...HIDDEN_PAGES.map((h) => h.item.path)]
    expect(new Set(paths).size).toBe(paths.length)
  })

  it('主业务组 8 项: 工作台退役 (2026-11-15) 后首项 = 客户管理; 询报价记录 (ticket 03) 后接历史计价台账; 项目容器化 + 基地管理 + 基地经营 (V451 ticket 01)', () => {
    const main = MENU_GROUPS.find((g) => g.title === '主业务')
    if (!main) throw new Error('测试前置不满足: 菜单里没有「主业务」组')
    expect(main.items.map((i) => i.name)).toEqual([
      'customers',
      'inquiry',
      'pricinghistory',
      'projects',
      'suppliers',
      'base',
      'base-operating',
      'settle',
    ])
  })

  it('财务组 14 项: 经营总览 (2026-12-25 ticket 09) 追加在业务时间线后; 对账异常中心 2026-12-25 追加在项目月度对账台账后; 项目月度对账台账 2026-12-24 追加在业务时间线后; 业务时间线在财务看板后; 薪酬管理 2026-11-14 自人力组搬入; 保密区薪酬管理 2026-12-23 挪回人力资源管理中心', () => {
    const fin = MENU_GROUPS.find((g) => g.title === '财务')
    if (!fin) throw new Error('测试前置不满足: 菜单里没有「财务」组')
    expect(fin.items.map((i) => i.name)).toEqual([
      'ar',
      'ap',
      'cost',
      'invoices',
      'finboard',
      'timeline',
      'operating',
      'reconcile',
      'reconcileexceptions',
      'reim',
      'exptree',
      'coacct',
      'acctsubject',
      'payroll',
    ])
    // 组内图标不撞车 (F63 先例: 报销管理因收款管理已占 Receipt 而改 Wallet)
    const icons = fin.items.map((i) => i.icon)
    expect(new Set(icons).size).toBe(icons.length)
  })

  it('流程审批组与组织与配置组退役 (2026-11-04): 审批记录并入审批中心签; 系统组 2026-11-05 置底收系统管理一项', () => {
    expect(MENU_GROUPS.find((g) => g.title === '流程审批')).toBeUndefined()
    expect(MENU_GROUPS.find((g) => g.title === '组织与配置')).toBeUndefined()
    const sys = MENU_GROUPS.find((g) => g.title === '系统')
    if (!sys) throw new Error('测试前置不满足: 菜单里没有「系统」组')
    expect(sys.items.map((i) => i.name)).toEqual(['sysadmin'])
    // 系统组必须垫底 (一级标签最下方)
    expect(MENU_GROUPS[MENU_GROUPS.length - 1]?.title).toBe('系统')
    const fin = MENU_GROUPS.find((g) => g.title === '财务')
    if (!fin) throw new Error('测试前置不满足: 菜单里没有「财务」组')
    expect(fin.items.map((i) => i.name)).toContain('reim')
  })

  it('原企微「人事」组连根退役 (含五个无实现占位项), 人事域入口全部在「人力资源管理中心」', () => {
    expect(MENU_GROUPS.find((g) => g.title === '人事')).toBeUndefined()
  })

  it('行政组三项: 固定资产 + 公司资料 + 公司资料树 (KB7 menu:kbfiles; 2026-12-16 树刀 menu:kbfiletree V323)', () => {
    const adm = MENU_GROUPS.find((g) => g.title === '行政')
    if (!adm) throw new Error('测试前置不满足: 菜单里没有「行政」组')
    expect(adm.items.map((i) => i.name)).toEqual(['assets', 'kbfiles', 'kbfiletree'])
  })

  it('台账三本登记簿收进中心组尾部 (电子合同 → 社保公积金 → 行政资产), 保密区薪酬管理 2026-12-23 垫组末', () => {
    const center = MENU_GROUPS.find((g) => g.title === '人力资源管理中心')
    if (!center) throw new Error('测试前置不满足: 菜单里没有「人力资源管理中心」组')
    const tail = center.items.slice(-4).map((i) => i.name)
    expect(tail).toEqual(['econtract', 'social', 'adminasset', 'payroll-confidential'])
  })
})
