<script setup lang="ts">
// 对账看板汇总面板 (reconcile ticket 09, 只读):
// 数据源 = 同页台账行 (GET /api/reconcileLedger) + 供应商汇总行 (GET /api/settleSupplierBalances);
// 月度趋势/客户汇总/项目合计与项目明细共用同一批入账金额, 跨月发生额累加、余额取期末值;
// 供应商实际未付余额及其三组成 (未成单/已成单未打款/部分付款剩余) 只在供应商维度汇总,
// 不按比例拆分到项目、不并入项目未结算金额。单位切换仅展示换算, 原始金额始终可还原.
import { computed, shallowRef } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  RECONCILE_MONEY_COLS, RECONCILE_SUPPLIER_COLS, RECONCILE_SUPPLIER_TEXT_COLS,
  reconcileCustomerMoney, reconcileCustomerRows, reconcileCustomerTotal, reconcileMoney,
  reconcileMoneyTip, reconcileSettlementText, reconcileStateTone, reconcileSupplierTotal,
  reconcileTrendRows, reconcileTrendTotal, reconcileVerifyText, reconcileVerifyTone,
  type ReconcileCustomerSummaryRow, type ReconcileTrendRow,
} from '@/biz/reconcile'
import type { ReconcileRow, ReconcileSupplierBalance, ReconcileUnit } from '@/data/reconcile'

type MoneyColDef = typeof RECONCILE_MONEY_COLS[number]

const props = defineProps<{
  rows: ReconcileRow[]
  suppliers: ReconcileSupplierBalance[]
  hidden: string[]
  supplierHidden: string[]
  supplierDenied: boolean
  unit: ReconcileUnit
}>()

const page = shallowRef(1)
const pageSize = shallowRef(20)
const unitLabel = computed(() => (props.unit === 'wan' ? '万元' : '元'))
const visibleMoneyCols = computed(() => RECONCILE_MONEY_COLS.filter((c) => !props.hidden.includes(c.key)))

const trendRows = computed(() => reconcileTrendRows(props.rows))
const trendTotal = computed(() => reconcileTrendTotal(props.rows))
const customerRows = computed(() => reconcileCustomerRows(props.rows))
const customerTotal = computed(() => reconcileCustomerTotal(props.rows))
const supplierTotal = computed(() => reconcileSupplierTotal(props.suppliers))
const projectCount = computed(() => new Set(props.rows.map((r) => r.proj)).size)

function moneyCellText(record: Record<string, unknown>, col: MoneyColDef, total = false): string {
  const target = record as Record<string, string | null>
  const value = target[col.key] ?? null
  if (!total && col.settledGated) {
    return reconcileCustomerMoney({ customerSettled: record.customerSettled !== false }, value, props.unit)
  }
  return reconcileMoney(value, props.unit)
}

function cellText(row: ReconcileTrendRow | ReconcileCustomerSummaryRow, col: MoneyColDef, total = false): string {
  return moneyCellText(row as unknown as Record<string, unknown>, col, total)
}

function cellTip(row: ReconcileTrendRow | ReconcileCustomerSummaryRow, col: MoneyColDef): string {
  return reconcileMoneyTip((row as unknown as Record<string, string | null>)[col.key] ?? null, props.unit)
}

function numVal(v: string | null | undefined, gated = false, settled = true): string | null {
  if (gated && !settled) return null
  if (v === null || v === undefined || v === '') return null
  return reconcileMoney(v, props.unit)
}

const trendCols = computed<OaCol<ReconcileTrendRow>[]>(() => [
  { key: 'month', title: '月份', width: 'w-[92px]', strong: true, filterType: 'month', text: (r) => r.month || '—', filterValue: (r) => r.month || '' },
  ...visibleMoneyCols.value.map((c): OaCol<ReconcileTrendRow> => ({
    key: c.key, title: c.title, num: true, filterType: 'num',
    text: (r) => cellText(r, c),
    filterValue: (r) => numVal((r as unknown as Record<string, string | null>)[c.key]),
    sortValue: (r) => numVal((r as unknown as Record<string, string | null>)[c.key]),
    tip: (r) => cellTip(r, c),
  })),
])

function trendFootCell(key: string): string {
  if (key === 'month') return '合计'
  const col = visibleMoneyCols.value.find((c) => c.key === key)
  if (!col) return ''
  return moneyCellText(trendTotal.value as unknown as Record<string, unknown>, col, true)
}

const customerCols = computed<OaCol<ReconcileCustomerSummaryRow>[]>(() => {
  const out: OaCol<ReconcileCustomerSummaryRow>[] = []
  if (!props.hidden.includes('customerShort')) {
    out.push({
      key: 'customerShort', title: '客户', strong: true, filterType: 'enum',
      text: (r) => r.label || '—', filterValue: (r) => r.label || '', tip: (r) => r.label,
    })
  }
  out.push({ key: 'projectCount', title: '项目数', num: true, filterType: 'num', text: (r) => String(r.projectCount), filterValue: (r) => r.projectCount, sortValue: (r) => r.projectCount })
  out.push({
    key: 'customerSettlementState', title: '客户结算', type: 'badge', filterType: 'enum',
    text: (r) => reconcileSettlementText(r.customerSettled, r.customerSettlementState),
    tone: (r) => reconcileStateTone(reconcileSettlementText(r.customerSettled, r.customerSettlementState)),
  })
  for (const c of visibleMoneyCols.value) {
    out.push({
      key: c.key, title: c.title, num: true, filterType: 'num',
      text: (r) => cellText(r, c),
      filterValue: (r) => numVal((r as unknown as Record<string, string | null>)[c.key], c.settledGated, r.customerSettled),
      sortValue: (r) => numVal((r as unknown as Record<string, string | null>)[c.key], c.settledGated, r.customerSettled),
      tip: (r) => cellTip(r, c),
    })
  }
  out.push({
    key: 'pendingVerify', title: '核实状态', type: 'badge', filterType: 'enum',
    text: (r) => reconcileVerifyText(r), tone: (r) => reconcileVerifyTone(r),
  })
  return out
})

function customerFootCell(key: string): string {
  if (key === 'customerShort') return '合计'
  if (key === 'projectCount') return String(projectCount.value)
  if (key === 'customerSettlementState' || key === 'pendingVerify') return ''
  const col = visibleMoneyCols.value.find((c) => c.key === key)
  if (!col) return ''
  return moneyCellText(customerTotal.value as unknown as Record<string, unknown>, col, true)
}

const supplierCols = computed<OaCol<ReconcileSupplierBalance>[]>(() => {
  const out: OaCol<ReconcileSupplierBalance>[] = []
  for (const c of RECONCILE_SUPPLIER_TEXT_COLS) {
    if (props.supplierHidden.includes(c.key)) continue
    out.push({
      key: c.key, title: c.title, strong: c.key === 'supplierName', filterType: 'enum',
      text: (r) => (c.key === 'sup' ? r.sup : c.key === 'payer' ? r.payer : r.supplierName) || '—',
      filterValue: (r) => (c.key === 'sup' ? r.sup : c.key === 'payer' ? r.payer : r.supplierName) || '',
    })
  }
  for (const c of RECONCILE_SUPPLIER_COLS) {
    if (props.supplierHidden.includes(c.key)) continue
    out.push({
      key: c.key, title: c.title, num: true, filterType: 'num',
      text: (r) => reconcileMoney(r[c.key], props.unit),
      filterValue: (r) => numVal(r[c.key]),
      sortValue: (r) => numVal(r[c.key]),
      tip: (r) => reconcileMoneyTip(r[c.key], props.unit),
    })
  }
  return out
})

function supplierFootCell(key: string): string {
  if (key === RECONCILE_SUPPLIER_TEXT_COLS[0].key) return '合计'
  const col = RECONCILE_SUPPLIER_COLS.find((c) => c.key === key)
  if (!col) return ''
  return reconcileMoney(supplierTotal.value[col.key], props.unit)
}

const supplierEmpty = computed(() => (props.supplierDenied
  ? '当前身份无权查看供应商实际未付余额（仅在供应商维度汇总，不并入项目未结算金额）'
  : '暂无供应商汇总数据'))
</script>

<template>
  <div class="space-y-4">
    <section class="card flex min-h-0 flex-col">
      <div class="mb-2 flex items-center justify-between text-[13px] font-bold text-ink">
        <span>月度趋势</span>
        <span class="text-[12px] font-normal text-ink-3">单位：{{ unitLabel }} · 发生额按月累加，余额取月末/期末</span>
      </div>
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        :cols="trendCols"
        :rows="trendRows"
        :row-key="(r: ReconcileTrendRow) => r.month"
        :pager="false"
        :cap="false"
        empty-text="暂无月度趋势数据"
      >
        <template #foot>
          <tr v-if="trendRows.length">
            <td
              v-for="(c, i) in trendCols"
              :key="c.key"
              :class="i === 0 ? 'font-bold' : 'num font-bold'"
            >
              {{ trendFootCell(c.key) }}
            </td>
          </tr>
        </template>
      </OaTable>
    </section>

    <section class="card flex min-h-0 flex-col">
      <div class="mb-2 flex items-center justify-between text-[13px] font-bold text-ink">
        <span>客户汇总</span>
        <span class="text-[12px] font-normal text-ink-3">按客户归集（客户金额到项目为止，不分摊到供应商/执行明细）</span>
      </div>
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        :cols="customerCols"
        :rows="customerRows"
        :row-key="(r: ReconcileCustomerSummaryRow) => r.key"
        :pager="false"
        :cap="false"
        empty-text="暂无客户汇总数据"
      >
        <template #foot>
          <tr v-if="customerRows.length">
            <td
              v-for="(c, i) in customerCols"
              :key="c.key"
              :class="i === 0 ? 'font-bold' : 'num font-bold'"
            >
              {{ customerFootCell(c.key) }}
            </td>
          </tr>
        </template>
      </OaTable>
    </section>

    <section class="card flex min-h-0 flex-col">
      <div class="mb-2 flex items-center justify-between text-[13px] font-bold text-ink">
        <span>供应商汇总</span>
        <span class="text-[12px] font-normal text-ink-3">
          供应商实际未付余额仅在供应商维度汇总，不按比例拆分到项目、不并入项目未结算
        </span>
      </div>
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        :cols="supplierCols"
        :rows="suppliers"
        :row-key="(r: ReconcileSupplierBalance) => `${r.sup}|${r.payer}`"
        :pager="false"
        :cap="false"
        :empty-text="supplierEmpty"
      >
        <template #foot>
          <tr v-if="suppliers.length">
            <td
              v-for="(c, i) in supplierCols"
              :key="c.key"
              :class="i === 0 ? 'font-bold' : 'num font-bold'"
            >
              {{ supplierFootCell(c.key) }}
            </td>
          </tr>
        </template>
      </OaTable>
      <div
        v-if="supplierDenied"
        class="mt-2 text-[12px] text-ink-3"
      >
        当前身份无供应商余额查看权限：未成单/已成单未打款/部分付款剩余不返回。
      </div>
    </section>
  </div>
</template>
