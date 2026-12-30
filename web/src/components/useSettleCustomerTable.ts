// 客户结算明细表格派生 (自 SettleCustomerDetailDrawer 抽出, 控制抽屉行数; 域前缀件共置):
// 客户计价行 + 执行侧明细子行 + 未匹配供应商行; 列集合按是否有申请切换; 行内金额/差额实时现算。
import { computed, ref, watch, type ComputedRef, type Ref } from 'vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  customerDiff,
  customerLineAmount,
  customerLineFinal,
  customerLineKeyOf,
  customerTotals,
  groupSupplierLines,
  supplierAmountByKey,
} from '@/biz/settleCustomer'
import type {
  SettleCustomerDetail,
  SettleCustomerLine,
  SettleCustomerPeriod,
  SettleCustomerSupplierLine,
  SettleCustomerView,
} from '@/data/settleCustomer'
import { centsAdd, centsSub, centsSum } from '@/biz/money'
import { money } from '@/utils/format'

export interface TableRow {
  key: string
  kind: 'customer' | 'detail' | 'supplier' | 'unmatched-title'
  customer: SettleCustomerLine | null
  detail?: SettleCustomerDetail | null
  supplier: SettleCustomerSupplierLine | null
  /** 同客户计价行多行时仅首行挂执行成本与差额 */
  firstInGroup?: boolean
}

export interface TableFootCell {
  key: string
  text: string
  num: boolean
}

export function useSettleCustomerTable(opts: {
  view: Ref<SettleCustomerView | null>
  lines: Ref<SettleCustomerLine[]>
  customerEntered: ComputedRef<boolean>
  gross?: Ref<boolean>
  grossTotal?: ComputedRef<number>
  period?: ComputedRef<SettleCustomerPeriod | null>
}) {
  const { view, lines, customerEntered, gross, period } = opts
  const hasApply = computed(() => !!view.value?.apply)
  const supplierGroups = computed(() => groupSupplierLines(view.value?.supplierLines ?? []))
  /** 展开状态按客户计价行归集 (默认全部折叠; 同计价行多行共享一次执行明细) */
  const expanded = ref<Record<string, boolean>>({})
  watch(view, () => { expanded.value = {} })
  function hasExecRows(l: SettleCustomerLine): boolean {
    if (gross?.value || !view.value?.apply) return false
    const key = customerLineKeyOf(l)
    if ((l.details?.length ?? 0) > 0) return true
    if ((supplierGroups.value.get(key)?.length ?? 0) > 0) return true
    return view.value.lines.some((v) => customerLineKeyOf(v) === key
      && (v.details?.length ?? 0) > 0)
  }
  function isExecExpanded(l: SettleCustomerLine): boolean {
    return expanded.value[customerLineKeyOf(l)] === true
  }
  function toggleExec(l: SettleCustomerLine): void {
    const key = customerLineKeyOf(l)
    expanded.value = { ...expanded.value, [key]: expanded.value[key] !== true }
  }
  function detailsByKey(): Map<string, SettleCustomerDetail[]> {
    const out = new Map<string, SettleCustomerDetail[]>()
    for (const l of [...lines.value, ...(view.value?.lines ?? [])]) {
      const key = customerLineKeyOf(l)
      const list = out.get(key) ?? []
      for (const d of l.details ?? []) {
        if (!list.some((x) => (x.detailId ?? x.stage) === (d.detailId ?? d.stage))) list.push(d)
      }
      if (list.length) out.set(key, list)
    }
    return out
  }
  const rows = computed<TableRow[]>(() => {
    const out: TableRow[] = []
    const v = view.value
    if (!v) return out
    const customerKeys = new Set<string>()
    const linkedKeys = new Set<string>()
    const firstKeys = new Set<string>()
    const detailsMap = detailsByKey()
    let seqNo = 0
    lines.value.forEach((l, i) => {
      const key = customerLineKeyOf(l)
      customerKeys.add(key)
      const firstInGroup = !firstKeys.has(key)
      firstKeys.add(key)
      out.push({
        key: `c:${l.rowKey ?? `${i}:${key}`}`, kind: 'customer', customer: l, supplier: null,
        firstInGroup,
      })
      if (!v.apply || gross?.value) return
      // 同一客户计价行多条明细时, 执行成本只挂一次 (默认折叠, 展开才出执行子行)
      if (linkedKeys.has(key)) return
      linkedKeys.add(key)
      if (expanded.value[key] !== true) return
      for (const d of detailsMap.get(key) ?? []) {
        out.push({ key: `d:${seqNo++}:${d.detailId ?? d.stage}`, kind: 'detail', customer: null, detail: d, supplier: null })
      }
      for (const s of supplierGroups.value.get(key) ?? []) {
        out.push({ key: `s:${seqNo++}`, kind: 'supplier', customer: null, supplier: s })
      }
    })
    if (v.apply) {
      const unmatched = v.supplierLines.filter((s) => !customerKeys.has(customerLineKeyOf(s)))
      if (unmatched.length) {
        out.push({ key: 'u:title', kind: 'unmatched-title', customer: null, supplier: null })
        for (const s of unmatched) {
          out.push({ key: `s:${seqNo++}`, kind: 'supplier', customer: null, supplier: s })
        }
      }
    }
    return out
  })
  function diffText(n: number): string {
    return `${n > 0 ? '+' : ''}${money(n)}`
  }
  /** 客户计价行归集的执行成本: 供应商行优先, 缺失时回退聚合视图行 (同项多行只计一次) */
  function supplierAmountOfKey(key: string): number | null {
    const matched = supplierGroups.value.get(key) ?? []
    if (matched.length) return supplierAmountByKey(view.value?.supplierLines ?? [], key)
    const aggregated = (view.value?.lines ?? []).filter((l) => customerLineKeyOf(l) === key)
    if (aggregated.some((l) => typeof l.supplierTotal === 'number'
      && (l.supplierTotal > 0 || (l.details?.length ?? 0) > 0))) {
      return centsSum(aggregated.map((l) => Number(l.supplierTotal) || 0))
    }
    return null
  }
  function sumFinalOf(rows: ReadonlyArray<{ finalAmount?: number, qty: number, ar: number | '' | string | null | undefined, coef?: number | '' | string | null, bonus?: number | '' | string | null }>): number {
    return rows.reduce((sum, l) => centsAdd(sum,
      typeof l.finalAmount === 'number' ? l.finalAmount : customerLineFinal(l)), 0)
  }
  /** 客户计价行归集后的客户最终金额: 编辑已存记录时仅替换当前记录一次 */
  function groupFinalOf(key: string): number {
    const current = sumFinalOf(lines.value.filter((l) => customerLineKeyOf(l) === key))
    const editing = period?.value
    if (!editing) return current
    const base = sumFinalOf((view.value?.lines ?? []).filter((l) => customerLineKeyOf(l) === key))
    const stored = sumFinalOf(editing.lines.filter((l) => customerLineKeyOf(l) === key))
    return centsAdd(centsSub(base, stored), current)
  }
  function supplierAmountCell(row: TableRow): string {
    if (row.supplier) return money(row.supplier.amount)
    if (row.kind === 'detail') return money(Number(row.detail?.supplierTotal) || 0)
    if (!row.customer) return '—'
    if (row.firstInGroup === false) return '—'
    const amount = supplierAmountOfKey(customerLineKeyOf(row.customer))
    return amount === null ? '未结算' : money(amount)
  }
  function diffCell(row: TableRow): string {
    if (row.kind === 'detail') return '—'
    if (!row.customer) return '—'
    if (gross?.value) return '—'
    if (row.firstInGroup === false) return '—'
    if (!customerEntered.value) return '—'
    if (!view.value?.apply && !view.value?.supplierTotal) return '—'
    const key = customerLineKeyOf(row.customer)
    const sup = supplierAmountOfKey(key) ?? 0
    return diffText(customerDiff(groupFinalOf(key), sup))
  }
  const cols = computed<OaCol<TableRow>[]>(() => {
    const list: OaCol<TableRow>[] = [
      { key: 'stage', title: '客户环节 / 执行环节', width: 'w-[190px]' },
    ]
    if (hasApply.value) {
      list.push({
        key: 'supplier',
        title: '供应商 / 申请单号',
        width: 'w-[190px]',
        text: (r) => (r.supplier ? `${r.supplier.supplierName || r.supplier.sup} · ${r.supplier.applyCode}` : '—'),
      })
    }
    list.push(
      { key: 'type', title: '数据类型', strong: true, text: (r) => (r.kind === 'detail' ? (r.detail?.type ?? '') : r.customer ? r.customer.type : r.supplier ? r.supplier.type : '') },
      { key: 'unit', title: '单位', width: 'w-[70px]', text: (r) => (r.kind === 'detail' ? (r.detail?.unit ?? '') : r.customer ? r.customer.unit : r.supplier ? r.supplier.unit : '') },
      {
        key: 'queue',
        title: '队列',
        width: 'w-[94px]',
        text: (r) => (r.kind === 'detail' ? (r.detail?.queue ?? '') : r.customer ? r.customer.queue : r.supplier ? r.supplier.queue : '') || '—',
      },
      {
        key: 'pricingRemark',
        title: '计价备注',
        width: 'w-[120px]',
        tdClass: 'max-w-[140px] truncate',
        text: (r) => (r.kind === 'detail' ? (r.detail?.pricingRemark ?? '') : r.customer ? r.customer.pricingRemark : r.supplier ? r.supplier.pricingRemark : '') || '—',
      },
      { key: 'qty', title: '数量', num: true, width: 'w-[110px]' },
      // 单价列可能同行挂「曾调价」徽标 (~63px + gap 6px + td 内边距 28px), 需为输入框留足可视宽
      { key: 'price', title: '单价', num: true, width: 'w-[190px]' },
      {
        key: 'customerAmount',
        title: '客户金额',
        num: true,
        width: 'w-[120px]',
        strong: true,
        text: (r) => (r.kind === 'detail' ? '—' : r.customer
          ? (gross?.value ? '—' : money(customerLineAmount(r.customer.qty, r.customer.ar))) : '—'),
      },
    )
    if (!gross?.value) {
      list.push(
        { key: 'coef', title: '系数（%）', num: true, width: 'w-[86px]' },
        { key: 'bonus', title: '奖惩金额', num: true, width: 'w-[136px]' },
        {
          key: 'finalAmount',
          title: '小计（最终）',
          num: true,
          width: 'w-[128px]',
          strong: true,
          text: (r) => (r.kind === 'detail' ? '—' : r.customer ? money(customerLineFinal(r.customer)) : '—'),
        },
      )
    }
    if (hasApply.value) {
      list.push(
        { key: 'supplierAmount', title: '供应商金额', num: true, width: 'w-[120px]', text: (r) => supplierAmountCell(r) },
        { key: 'diff', title: '差额', num: true, width: 'w-[110px]', text: (r) => diffCell(r) },
      )
    }
    list.push({ key: 'remark', title: '备注', width: 'w-[180px]' })
    return list
  })
  function rowClassOf(row: TableRow): string {
    if (row.kind === 'supplier' || row.kind === 'detail') return 'oa-subrow text-ink-2'
    if (row.kind === 'unmatched-title') return 'oa-unmatched-title bg-panel-2 font-semibold'
    return 'oa-customer-row'
  }
  // 表尾合计按全部客户明细行算 (跨页一致; 执行明细/供应商子行不参与)
  const totals = computed(() => customerTotals(lines.value))
  const footCells = computed<TableFootCell[]>(() => cols.value.map((col, i) => {
    let text = i === 0 ? '合计' : ''
    if (col.key === 'customerAmount') text = money(gross?.value ? (opts.grossTotal?.value ?? 0) : totals.value.amount)
    else if (!gross?.value && col.key === 'bonus') text = money(totals.value.bonus)
    else if (!gross?.value && col.key === 'finalAmount') text = money(totals.value.final)
    return { key: col.key, text, num: col.num === true }
  }))
  return {
    rows, cols, rowClassOf, diffText, supplierGroups, totals, footCells,
    hasExecRows, isExecExpanded, toggleExec,
  }
}
