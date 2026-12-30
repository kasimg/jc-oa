// 按钮权限刀5-F6 长尾批: /exptree(7) + /coacct(3) + /messages(4) + /invoices(1) 写入口对点 ——
// · exp.tree: 新增一级分类(tree-add) + 调整挂点(hook-save) + 树行加子项/改名/删除 一二级两组
//   (tree-rename/tree-remove); exp.map: 新增映射 + 行编辑/删除 (map-save/map-remove), seed 树点
//   act:exp.tree/act:exp.map 同名对齐。展开钮/自检 input 纯读不闸。
// · coacct.edit: 页头新增 + 行内编辑/删除 (coacct/save|remove), seed 树点 act:coacct.edit 同名对齐。
// · notice: 只闸「发布公告」(/msg/publish); 「全部已读」/行点击 markRead = 本人已读动作,
//   writeAcl bases=["*"] 无点不闸 (自己读自己点无权限语义); 「去处理」导航不闸。
// · /invoices 划界: 「上传 PDF 发票并解析」弹窗解析未接通不落库, writeAcl 无对应端点不发明闸
//   (注释留档); 「客户名称映射」入口=打开抽屉 (读), 抽屉内按钮刀5-F3 已挂 ar.entry。
// 点集对照 permission-policy.json writeAcl + seed auth.sql。
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
// mock 轨语义 (biz-settle-list 先例): 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { AUTH_API_ON } from '@/data/auth'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')
/** stores/auth hasPoint 同构复算 (store 本体已由 auth-chain 钉过): can 非数组 = 兜底 !AUTH_API_ON */
function hasPointWith(can: string[] | undefined, point: string): boolean {
  if (!Array.isArray(can)) return !AUTH_API_ON
  return can.includes(point)
}

describe('/exptree 支出分类 (views/exptree/index.vue)', () => {
  const view = src('views/exptree/index.vue')
  it('页头新增一级 + 调整挂点 + 树行加子项/改名/删除两组 = exp.tree (tree-add/hook-save/rename/remove)', () => {
    expect(view.match(/auth\.hasPoint\(PT\['exp\.tree'\]\)/g)?.length).toBe(4) // 页头 + 调整挂点 + 一二级两组 template
  })
  it('备注映射新增/编辑/删除 = exp.map (map-save/map-remove)', () => {
    expect(view.match(/auth\.hasPoint\(PT\['exp\.map'\]\)/g)?.length).toBe(2) // 新增钮 + 行内 template
  })
  it('旧「不置灰」句已翻 Q2 定案表述 (D3 同款翻面)', () => {
    expect(view).toContain('resolved 权限集纯映射')
    expect(view).not.toContain('不置灰按钮')
  })
})

describe('/coacct 公司账户 (views/coacct/index.vue)', () => {
  const view = src('views/coacct/index.vue')
  it('页头新增 + 行内编辑/删除 = coacct.edit (coacct/save|remove), 旧「不灰化不隐藏」句翻面', () => {
    expect(view.match(/auth\.hasPoint\(PT\['coacct\.edit'\]\)/g)?.length).toBe(2)
    expect(view).toContain('resolved 权限集纯映射')
    expect(view).not.toContain('不做角色闸口')
  })
})

describe('/messages 消息中心 (views/messages/index.vue)', () => {
  const view = src('views/messages/index.vue')
  it('只闸「发布公告」= notice (msg/publish)', () => {
    expect(view.match(/auth\.hasPoint\(PT\['notice'\]\)/g)?.length).toBe(2) // useTopbarActions + template fallback 同源
    expect(view).toContain('发布公告')
  })
  it('本人已读动作不闸: 全部已读/行点击 markRead 无点闸 (writeAcl bases=["*"])', () => {
    expect(view).toContain('@click="readAll"')
    expect(view.match(/hasPoint\(/g)?.length).toBe(2) // 全页仅公告 (顶栏与回退槽)
  })
})

describe('/invoices 票据管理 划界不闸', () => {
  const view = src('views/invoices/index.vue')
  it('上传 PDF 弹窗无 writeAcl 对应不发明闸, 注释钉明; 名称映射入口靠 CustMapPanel (F3 已闸)', () => {
    expect(view).not.toContain('hasPoint(')
    expect(view).toContain('不发明闸')
    expect(src('components/CustMapPanel.vue')).toContain("auth.hasPoint(PT['ar.entry'])")
  })
})

describe('auth store 轨形态 (hasPoint 底座, 与 F2/F3/F4/F5 同构)', () => {
  it('mock 轨 (无 can 字段): 恒真 —— 各钮照旧全显', () => {
    expect(hasPointWith(undefined, 'exp.tree')).toBe(true)
    expect(hasPointWith(undefined, 'coacct.edit')).toBe(true)
    expect(hasPointWith(undefined, 'notice')).toBe(true)
  })
  it('真轨财务会话 (seed role5 切片): 持 exp.tree/exp.map/coacct.edit, 无 notice 不可发公告', () => {
    const finCan = ['exp.tree', 'exp.map', 'coacct.edit', 'ar.invoice', 'bank.rule']
    for (const pt of finCan) expect(hasPointWith(finCan, pt)).toBe(true)
    expect(hasPointWith(finCan, 'notice')).toBe(false)
  })
  it('真轨员工会话 (seed role9 切片): exp/coacct/notice 全无 —— 三页写钮全隐, 消息已读照常', () => {
    const empCan = ['flow.apply', 'reim.apply', 'payslip.approve', 'leave.apply']
    expect(hasPointWith(empCan, 'exp.tree')).toBe(false)
    expect(hasPointWith(empCan, 'exp.map')).toBe(false)
    expect(hasPointWith(empCan, 'coacct.edit')).toBe(false)
    expect(hasPointWith(empCan, 'notice')).toBe(false)
  })
})
