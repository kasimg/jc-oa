// 按钮权限刀5-F4: /suppliers(2) + /supplier admin 形态(2) + 变更审批(1 判据) + /contracts(2) 写入口
// 按 writeAcl 点显隐 ——
// · supplier.edit: 邀请建号(/api/supplier/invite)、重发口令(resend-invite, 列表行内+详情头部同点)、
//   停用/启用(/api/supplier/toggle, 列表行内+详情头部同点)、信息变更商务确认/驳回(/api/supplier/change-review)。
// · contract.edit: 页头新建 + 行内编辑(POST /api/contracts/save 新增编辑合一)。
// · 双形态坑: src/views/supplier/index.vue 与 SupplierChangeTab 随主站组件被门户 (web/portal) 复用,
//   门户 main.ts 未装 pinia —— supplier 形态 auth 恒 undefined 不触 store (门户走归属轨不闸, 无角色点集)。
// · /customers 补漏核对: 列表新增(customer.edit) + /customer 详情编辑/停启 + 合同卡两处(contract.edit)
//   F 批前已接, 无漏网。不闸: SupplierChangeDrawer (admin 形态无唤起钮 F16 已删, 提交钮在弹窗内),
//   合同明细/导出 CSV 纯前端。点集对照 permission-policy.json writeAcl + seed auth.sql。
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

describe('/suppliers 列表 (views/suppliers/index.vue)', () => {
  const view = src('views/suppliers/index.vue')
  it('页头「邀请供应商入驻」+ 行内「重发口令」+ 行内「停用/启用」= supplier.edit (invite/resend-invite/toggle)', () => {
    expect(view.match(/auth\.hasPoint\(PT\['supplier\.edit'\]\)/g)?.length).toBe(4) // 顶栏+回退槽邀请 + 行内重发/停启
  })
})

describe('/supplier 详情 (views/supplier/index.vue, admin/supplier 双形态)', () => {
  const view = src('views/supplier/index.vue')
  it('admin 形态: 重发门户口令 + 停用/启用 = supplier.edit (resend-invite/toggle)', () => {
    expect(view.match(/auth\?\.hasPoint\(PT\['supplier\.edit'\]\)/g)?.length).toBe(4) // 顶栏+回退槽各 2
  })
  it('双形态: supplier 形态 auth 恒 undefined 不触 pinia (门户 main.ts 未装), 注释钉明', () => {
    expect(view).toContain('const auth = isSupplier ? undefined : useAuthStore()')
    expect(view).toContain('main.ts 未装 pinia')
  })
  it('变更审批 (SupplierChangeTab footer 通过/驳回) = supplier.edit (change-review), 同双形态律', () => {
    const tab = src('components/SupplierChangeTab.vue')
    expect(tab).toContain("canReview(cur) && auth?.hasPoint(PT['supplier.edit'])")
    expect(tab).toContain('const auth = props.isSupplier ? undefined : useAuthStore()')
  })
})

describe('/contracts 客户合同 (views/contracts/index.vue)', () => {
  const view = src('views/contracts/index.vue')
  it('页头新建 + 行内编辑 = contract.edit (contracts/save 新增编辑合一); 导出 CSV 纯前端不闸', () => {
    expect(view.match(/auth\.hasPoint\(PT\['contract\.edit'\]\)/g)?.length).toBe(2)
    expect(view).toContain('function exportCsv')
    expect(view).not.toContain("hasPoint('customer")
  })
})

describe('/customers 补漏核对 (既有闸在位回归钉)', () => {
  it('列表新增=customer.edit 已接; /customer 详情编辑/停启 + 合同卡两处已接 (customer.edit/contract.edit)', () => {
    expect(src('views/customers/index.vue')).toContain("auth.hasPoint(PT['customer.edit'])")
    const detail = src('views/customer/index.vue')
    expect(detail.match(/auth\.hasPoint\(PT\['customer\.edit'\]\)/g)?.length).toBe(3) // 顶栏+回退槽
    expect(detail.match(/auth\.hasPoint\(PT\['contract\.edit'\]\)/g)?.length).toBe(3) // 顶栏+回退槽+行内
  })
})

describe('auth store 轨形态 (hasPoint 底座, 与 F2/F3 同构)', () => {
  it('mock 轨 (无 can 字段): 恒真 —— 各钮照旧全显', () => {
    expect(hasPointWith(undefined, 'supplier.edit')).toBe(true)
    expect(hasPointWith(undefined, 'contract.edit')).toBe(true)
  })
  it('真轨商务会话 (seed role2 切片): 持 supplier.edit/contract.edit, 无 supplier.selfEdit', () => {
    const bizCan = ['supplier.edit', 'contract.edit', 'contract.start']
    expect(hasPointWith(bizCan, 'supplier.edit')).toBe(true)
    expect(hasPointWith(bizCan, 'contract.edit')).toBe(true)
    expect(hasPointWith(bizCan, 'supplier.selfEdit')).toBe(false)
  })
  it('真轨供应商会话 (seed role4 切片): 只有 selfEdit (门户归属轨), 无 supplier.edit/contract.edit', () => {
    const supCan = ['supplier.selfEdit', 'contract.supConfirm', 'settle.confirm', 'settle.reject', 'bill.gen', 'bill.upload']
    expect(hasPointWith(supCan, 'supplier.selfEdit')).toBe(true)
    expect(hasPointWith(supCan, 'supplier.edit')).toBe(false)
    expect(hasPointWith(supCan, 'contract.edit')).toBe(false)
  })
  it('真轨财务会话 (seed role5 切片): 供应商页只读 —— 无 supplier.edit/contract.edit', () => {
    const finCan = ['settle.finApprove', 'settle.pay', 'ar.invoice', 'bank.rule', 'exp.tree', 'coacct.edit']
    expect(hasPointWith(finCan, 'supplier.edit')).toBe(false)
    expect(hasPointWith(finCan, 'contract.edit')).toBe(false)
  })
})
