// 客户结算明细双表派生 (工单 03 自单表重构为客/执独立双表 + 9 列像素级垂直对齐):
// 上表 = 纯客户侧应收录入 (10 列: 9 核心列 + 36px 加行列; 含税总额态保留 9 列骨架隐藏加行列);
// 下表 = 纯执行侧供应商应付对照 (9 列与上表前 9 列对齐, 末列跨占 140px 保持右缘齐平)。
import { computed, type ComputedRef, type Ref } from 'vue'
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
import { decText } from '@/biz/decimal'

export interface ExecTableRow {
  key: string
  kind: 'supplier' | 'detail'
  pricingKey: string
  stage: string
  queue: string
  customerStageName: string
  type: string
  unit: string
  pricingRemark: string
  supplierLabel: string
  qtyText: string
  priceText: string
  rawAmount: number | null
  coefText: string
  bonus: number
  amount: number
  unmatched: boolean
  firstInGroup: boolean
  groupDiff: number | null
  tipText: string
}

export function useSettleCustomerTable(opts: {
  view: Ref<SettleCustomerView | null>
  lines: Ref<SettleCustomerLine[]>
  customerEntered: ComputedRef<boolean>
  gross?: Ref<boolean>
  period?: ComputedRef<SettleCustomerPeriod | null>
}) {
  const { view, lines, customerEntered, gross, period } = opts
  const supplierGroups = computed(() => groupSupplierLines(view.value?.supplierLines ?? []))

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

  function sumFinalOf(
    rows: ReadonlyArray<{
      finalAmount?: number
      qty: number
      ar: number | '' | string | null | undefined
      coef?: number | '' | string | null
      bonus?: number | '' | string | null
    }>,
  ): number {
    return rows.reduce(
      (sum, l) => centsAdd(sum, typeof l.finalAmount === 'number' ? l.finalAmount : customerLineFinal(l)),
      0,
    )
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

  /** 上表 · 纯客户侧录入列定义 (与下表严格共享前 8 列像素宽度 + 第 9/10 列齐平) */
  const customerCols = computed<OaCol<SettleCustomerLine>[]>(() => {
    const isGross = gross?.value === true
    const list: OaCol<SettleCustomerLine>[] = [
      { key: 'stageQueue', title: '客户环节 / 队列', width: 'w-[146px]' },
      { key: 'typeSpec', title: '数据类型 / 单位 · 计价备注', width: 'w-[182px]' },
      { key: 'qty', title: '结算数量', num: true, width: 'w-[124px]' },
      { key: 'price', title: '客户结算单价', num: true, width: 'w-[118px]' },
      {
        key: 'customerAmount',
        title: '客户金额',
        num: true,
        width: 'w-[136px]',
        tdClass: 'font-mono font-semibold tabular-nums text-ink',
      },
      { key: 'coef', title: '系数（%）', num: true, width: 'w-[74px]' },
      { key: 'bonus', title: '奖惩金额', num: true, width: 'w-[114px]' },
      {
        key: 'finalAmount',
        title: '客户小计',
        num: true,
        width: 'w-[150px]',
        thClass: 'sub-col',
        tdClass: 'sub-cell font-mono font-bold tabular-nums text-ink',
      },
      { key: 'remark', title: '备注', width: isGross ? 'w-[140px]' : 'w-[104px]' },
    ]
    if (!isGross) {
      list.push({
        key: 'addRow',
        title: '',
        width: 'w-[36px]',
        thClass: 'text-center',
        tdClass: 'text-center',
      })
    }
    return list
  })

  // 表尾合计按全部客户明细行算 (跨页一致)
  const totals = computed(() => customerTotals(lines.value))

  function supplierRowTip(s: SettleCustomerSupplierLine, customerStageName: string, unmatched: boolean): string {
    const parts = [
      unmatched ? '未匹配计价行（计入应付，不强行分摊）' : `归属客户环节：${customerStageName}`,
      `${s.supplierName || s.sup} · ${s.applyCode}`,
      s.pricingRemark ? `计价备注：${s.pricingRemark}` : '',
    ].filter(Boolean)
    return parts.join(' ｜ ')
  }

  function buildSupplierExecRow(opts: {
    rowKey: string
    pricingKey: string
    s: SettleCustomerSupplierLine
    customerStageName: string
    unmatched: boolean
    firstInGroup: boolean
    groupDiff: number | null
  }): ExecTableRow {
    const { rowKey, pricingKey, s, customerStageName, unmatched, firstInGroup, groupDiff } = opts
    const rawAmount = s.price === '' ? null : customerLineAmount(s.qty, s.price)
    return {
      key: rowKey,
      kind: 'supplier',
      pricingKey,
      stage: s.stage || '—',
      queue: s.queue || '',
      customerStageName,
      type: s.type || '—',
      unit: s.unit || '',
      pricingRemark: s.pricingRemark || '',
      supplierLabel: [s.supplierName || s.sup, s.applyCode].filter(Boolean).join(' · '),
      qtyText: decText(s.qty),
      priceText: s.price === '' ? '—' : decText(s.price),
      rawAmount,
      coefText: s.coef == null || s.coef === '' ? '100' : String(s.coef),
      bonus: Number(s.bonus) || 0,
      amount: s.amount,
      unmatched,
      firstInGroup,
      groupDiff,
      tipText: supplierRowTip(s, customerStageName, unmatched),
    }
  }

  /** 下表 · 执行侧供应商应付对照行 (同计价行仅挂一次执行成本; 未匹配行置表尾独立展示) */
  const execRows = computed<ExecTableRow[]>(() => {
    const v = view.value
    if (!v || !v.apply) return []
    const out: ExecTableRow[] = []
    const hasEditLines = lines.value.length > 0
    // 含税总额月 (period.lines=[]) 或存量多笔未选原记录态, 回退 view.lines 构造匹配键与归属环节标签
    const refLines = hasEditLines ? lines.value : (v.lines ?? [])
    const customerKeys = new Set<string>()
    const stageNameByKey = new Map<string, string>()
    for (const l of refLines) {
      const k = customerLineKeyOf(l)
      customerKeys.add(k)
      if (!stageNameByKey.has(k)) stageNameByKey.set(k, l.customerStageName || l.stage || '—')
    }
    const detailsMap = detailsByKey()
    const linkedKeys = new Set<string>()
    let seqNo = 0

    for (const l of refLines) {
      const key = customerLineKeyOf(l)
      if (linkedKeys.has(key)) continue
      linkedKeys.add(key)
      const stageName = stageNameByKey.get(key) ?? '—'
      const matched = supplierGroups.value.get(key) ?? []
      if (matched.length) {
        const groupSupTotal = supplierAmountByKey(v.supplierLines, key)
        const groupDiff = hasEditLines && customerEntered.value && !gross?.value
          ? customerDiff(groupFinalOf(key), groupSupTotal)
          : null
        matched.forEach((s, idx) => {
          out.push(buildSupplierExecRow({
            rowKey: `s:${seqNo++}:${s.applyCode}:${s.sup}`,
            pricingKey: key,
            s,
            customerStageName: stageName,
            unmatched: false,
            firstInGroup: idx === 0,
            groupDiff,
          }))
        })
      } else {
        for (const d of detailsMap.get(key) ?? []) {
          const amount = Number(d.supplierTotal) || 0
          out.push({
            key: `d:${seqNo++}:${d.detailId ?? d.stage ?? ''}`,
            kind: 'detail',
            pricingKey: key,
            stage: d.stage || '—',
            queue: d.queue || '',
            customerStageName: stageName,
            type: d.type || '—',
            unit: d.unit || '',
            pricingRemark: d.pricingRemark || '',
            supplierLabel: '执行聚合汇总',
            qtyText: '—',
            priceText: '—',
            rawAmount: null,
            coefText: '—',
            bonus: 0,
            amount,
            unmatched: false,
            firstInGroup: true,
            groupDiff: hasEditLines && customerEntered.value && !gross?.value ? customerDiff(groupFinalOf(key), amount) : null,
            tipText: `归属客户环节：${stageName}${d.pricingRemark ? ` ｜ 计价备注：${d.pricingRemark}` : ''}`,
          })
        }
      }
    }

    for (const s of v.supplierLines) {
      const key = customerLineKeyOf(s)
      if (customerKeys.has(key)) continue
      out.push(buildSupplierExecRow({
        rowKey: `u:${seqNo++}:${s.applyCode}:${s.sup}`,
        pricingKey: key,
        s,
        customerStageName: '未匹配计价行',
        unmatched: true,
        firstInGroup: false,
        groupDiff: null,
      }))
    }

    return out
  })

  const execCols: OaCol<ExecTableRow>[] = [
    { key: 'stageQueue', title: '执行环节 / 队列', width: 'w-[146px]' },
    { key: 'typeSpec', title: '数据类型 / 单位 · 供应商', width: 'w-[182px]' },
    { key: 'qty', title: '执行数量', num: true, width: 'w-[124px]' },
    { key: 'price', title: '执行结算单价', num: true, width: 'w-[118px]' },
    { key: 'execAmount', title: '执行金额', num: true, width: 'w-[136px]' },
    { key: 'coef', title: '系数（%）', num: true, width: 'w-[74px]' },
    { key: 'bonus', title: '奖惩金额', num: true, width: 'w-[114px]' },
    {
      key: 'supplierAmount',
      title: '供应商小计',
      num: true,
      width: 'w-[150px]',
      thClass: 'sub-col',
      tdClass: 'sub-cell font-mono font-bold tabular-nums text-ink',
    },
    { key: 'diffNote', title: '双侧差额 / 备注', num: true, width: 'w-[140px]' },
  ]

  const execTotals = computed(() => {
    const list = execRows.value
    const rawItems = list.filter((r) => r.rawAmount !== null)
    return {
      count: list.length,
      unmatchedCount: list.filter((r) => r.unmatched).length,
      hasRawAmount: rawItems.length > 0,
      rawAmount: centsSum(rawItems.map((r) => r.rawAmount!)),
      bonus: centsSum(list.map((r) => r.bonus)),
      amount: centsSum(list.map((r) => r.amount)),
    }
  })

  return {
    customerCols,
    totals,
    execRows,
    execCols,
    execTotals,
  }
}
