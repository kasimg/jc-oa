// 结算 / 应付表格的导出列 (2026-11-07 假入口清账: 原「导出（mock）」只弹提示不出文件, 改真导出) ——
// 列 = 页面表格看得见的列 (勾选框 / 操作列不出), 取值 = 页面同款显示; 金额类列挂 acl:
// 服务端字段权限 HIDE 整键不发, 行集全缺 = 本角色看不到这列 → 整列不进文件 (utils/csv csvTable)。
// 数据只吃页面手里那份行 (已过服务端字段权限, 打码值即页面显示值), 不另查主档。
// 例外 (2026-12-11 结算单页头导出): 两 sheet xlsx 走服务端 POI (/settle/bill-export, 前端不引表格库戒律),
// 筛选四条件上行服务端同判据现查; mock 轨回落明细单 CSV (资产 ledger-export 先例), 列定义仍在本文件单源。
import { fetchBlob } from '@/api/http'
import { applyTotal, billFlow, payProgress } from '@/biz/settle'
import { csvTable, downloadBlob, downloadCsv, type CsvCol } from '@/utils/csv'
import { money, nowStr } from '@/utils/format'
import { PAY_KINDS, type ApScheduleRow, type PayTodoRow, type SettleApply, type SettleBill } from './settles'
import { SETTLE_API_ON, SETTLE_APPLIES } from './settleStore'

/** 金额格: 字段被隐藏 (整键不发) 或由缺值算出 NaN 时出空格, 不出「NaN」 */
function amt(v: number): string {
  return Number.isFinite(v) ? money(v) : ''
}

/** 单号格: 补结算单在页面挂「补结算」标, 导出带在单号后 */
function billNo(id: string, supplement: boolean): string {
  return supplement ? `${id}（补结算）` : id
}

/** 结算单「后续」= 审批流里还没走的节点名 (SRC billRest 同式): 结算单页「当前节点 / 后续」列与导出同源 */
export function billRest(b: SettleBill): string {
  return billFlow(b).filter((n) => n.st === 'wait').map((n) => n.n).join(' → ')
}

/** /ap 付款待办 (勾选导出): 业务类型 … 材料八列 */
const PAY_TODO_COLS: CsvCol<PayTodoRow>[] = [
  { head: '业务类型', cell: (r) => r.kind },
  { head: '单号', cell: (r) => r.id },
  { head: '收款方', cell: (r) => r.payee },
  { head: '摘要', cell: (r) => r.summary },
  { head: '金额（元）', cell: (r) => amt(r.amount), acl: (r) => r.amount },
  { head: '状态', cell: (r) => r.state },
  { head: '拆批（月中 / 月末）', cell: (r) => (r.kind === PAY_KINDS.settle ? `${amt(r.mid)} / ${amt(r.end)}` : '—'), acl: (r) => r.mid },
  { head: '材料', cell: (r) => (r.kind === PAY_KINDS.settle ? `盖章 ${r.stampCount} 发票 ${r.invCount}` : '—') },
]
export function payTodoCsv(rows: PayTodoRow[]): string {
  return csvTable(PAY_TODO_COLS, rows)
}

/** /ap 打款汇总表 (应付排期表, 按结算单汇总): 页头「导出打款汇总表」与表内「导出」同一份 */
const AP_SCHEDULE_COLS: CsvCol<ApScheduleRow>[] = [
  { head: '结算单号', cell: (r) => billNo(r.id, r.supplement) },
  { head: '需付款名称', cell: (r) => r.payee },
  { head: '供应商付款信息', cell: (r) => [r.holder || '—', r.acct || '—', r.bank || '—', r.bankNo || '—'].join('\n') },
  { head: '项目名称', cell: (r) => r.projs },
  { head: '应付款金额', cell: (r) => amt(r.amount), acl: (r) => r.amount },
  { head: '月中', cell: (r) => amt(r.mid), acl: (r) => r.mid },
  { head: '月末', cell: (r) => amt(r.end), acl: (r) => r.end },
  { head: '付款主体', cell: (r) => r.payer },
  { head: '付款方式', cell: (r) => r.payWay },
  { head: '状态', cell: (r) => r.state },
]
export function apScheduleCsv(rows: ApScheduleRow[]): string {
  return csvTable(AP_SCHEDULE_COLS, rows)
}

/** /settle 结算单 (勾选导出): 结算单号 … 当前节点 / 后续十列, 格内小字行照页面换行带出 */
const SETTLE_BILL_COLS: CsvCol<SettleBill>[] = [
  { head: '结算单号', cell: (b) => billNo(b.id, b.supplement) },
  { head: '供应商', cell: (b) => b.supplierName || b.sup },
  { head: '打款公司', cell: (b) => b.payer },
  { head: '付款月份', cell: (b) => `${b.payMonth}\n周期 ${b.periods.join('、')}` },
  { head: '关联申请', cell: (b) => `${b.applies.length} 张` },
  { head: '金额（元）', cell: (b) => amt(b.amount), acl: (b) => b.amount },
  { head: '拆批（月中 / 月末）', cell: (b) => [`${amt(b.mid)} / ${amt(b.end)}`, b.batchNote].filter(Boolean).join('\n'), acl: (b) => b.mid },
  {
    head: '材料',
    cell: (b) => `盖章件 ${b.stampFiles.length ? `${b.stampFiles.length} 份` : '缺'}\n发票 ${b.invFiles.length ? `${b.invFiles.length} 张` : '缺'}`,
  },
  { head: '付款备注', cell: (b) => b.payNote || '—' },
  { head: '当前节点 / 后续', cell: (b) => [b.state, billRest(b) ? `后续：${billRest(b)}` : '', b.rejectNote].filter(Boolean).join('\n') },
]
export function settleBillCsv(rows: SettleBill[]): string {
  return csvTable(SETTLE_BILL_COLS, rows)
}

/** /settle 结算单页头「导出」筛选条件 (兼容老四参 + 表头合并筛选与排序, 服务端现查跨页全量) */
interface BillExportFilters {
  kw?: string
  state?: string
  month?: string
  payer?: string
  colFilters?: string
  sortKey?: string
  sortDir?: string
}

/** 明细行 = 单信息 + 一条申请 (2026-12-13 改形: 一申请一行, 同单多申请多行;
 *  2026-12-14 单信息合并展示: xlsx 纵向合并单元格, CSV 回落续行单信息留空模拟;
 *  无申请单出一行空申请格; 月中/月末分解与付款历史不进明细——付款历史独立 sheet, mock 回落不含) */
interface DetailExportRow {
  b: SettleBill
  a?: SettleApply
  /** 同单段首行 (单信息列只首行出值, 续行留空 = xlsx 合并格语义) */
  first: boolean
}
const SETTLE_BILL_DETAIL_COLS: CsvCol<DetailExportRow>[] = [
  { head: '结算单号', cell: ({ b, first }) => (first ? billNo(b.id, b.supplement) : '') },
  { head: '供应商', cell: ({ b, first }) => (first ? b.supplierName || b.sup : '') },
  { head: '打款公司', cell: ({ b, first }) => (first ? b.payer : '') },
  { head: '付款月份', cell: ({ b, first }) => (first ? b.payMonth : '') },
  { head: '结算周期', cell: ({ b, first }) => (first ? b.periods.join('、') : '') },
  { head: '状态', cell: ({ b, first }) => (first ? b.state : '') },
  { head: '应付金额（元）', cell: ({ b, first }) => (first ? amt(b.amount) : ''), acl: ({ b }) => b.amount },
  { head: '已付（元）', cell: ({ b, first }) => (first ? amt(payProgress(b).paid) : ''), acl: ({ b }) => b.paidAmount },
  { head: '待付（元）', cell: ({ b, first }) => (first ? amt(payProgress(b).unpaid) : ''), acl: ({ b }) => b.paidAmount },
  { head: '申请单号', cell: ({ a }) => a?.id ?? '' },
  { head: '项目', cell: ({ a }) => a?.proj ?? '' },
  { head: '申请周期', cell: ({ a }) => a?.month ?? '' },
  { head: '付款方式', cell: ({ a }) => a?.way ?? '' },
  { head: '申请状态', cell: ({ a }) => a?.state ?? '' },
  { head: '结算金额（元）', cell: ({ a }) => (a ? amt(applyTotal(a)) : ''), acl: ({ b }) => b.amount },
  { head: '发起人', cell: ({ a }) => a?.pm ?? '' },
]
export function settleBillDetailCsv(rows: SettleBill[]): string {
  const flat: DetailExportRow[] = []
  for (const b of rows) {
    const linked = b.applies.map((id) => SETTLE_APPLIES.find((a) => a.id === id)).filter((a): a is SettleApply => !!a)
    if (!linked.length) flat.push({ b, first: true })
    else linked.forEach((a, i) => flat.push({ b, a, first: i === 0 }))
  }
  return csvTable(SETTLE_BILL_DETAIL_COLS, flat)
}

/** 页头「导出」: 真轨三 sheet xlsx (明细一申请一行/汇总/付款历史一笔一行, 服务端 POI 现查,
 *  文件名与后端 Content-Disposition 同名); mock 轨回落明细单 CSV (资产先例)。
 *  回文件名供 toast; rows 仅 mock 回落消费 (页面筛选后跨页全量) */
export async function exportBillsXlsx(filters: BillExportFilters, rows: SettleBill[]): Promise<string> {
  if (!SETTLE_API_ON) {
    const name = '结算单明细.csv'
    downloadCsv(name, settleBillDetailCsv(rows))
    return name
  }
  const name = `结算单导出_${nowStr().slice(0, 10)}.xlsx`
  downloadBlob(name, await fetchBlob('/settle/bill-export', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(filters),
  }))
  return name
}
