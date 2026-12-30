<script setup lang="ts">
// 支出核销 / 未归类池 尾区 (2026-10-14 自 views/bank/index.vue 抽出, A4 巨页拆分):
// 明细与核销两页签共享这一段; 核销弹窗留在父层(流水明细行也要开它), 点候选 emit 上抛。
import { computed } from 'vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  BANK_FLOWS, FLOW_DIRS, danglingAlerts, flowStats, writeOffCandidates, type BankFlow,
} from '@/data/banks'
import { usePager } from '@/composables/usePager'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { filterTableRows, sortTableRows } from '@/biz/tableFilter'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'
import { money } from '@/utils/format'
import { RECON_STATES } from '@/biz/state-texts.gen';
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const emit = defineEmits<{ 'write-off': [f: BankFlow] }>()
// P2 按钮闸 (刀5-F3): 「候选」开核销抽屉, 写走 /bank/writeoff = flow.match (流水明细行内核销钮同点,
// 抽屉内确认钮不重复闸); 导出 CSV 纯前端不闸
const auth = useAuthStore()

// 统计卡与悬空告警按数组现算: 写动作回灌后必须跟着重算, 故用 computed 而非 setup 一次性求值
const st = computed(() => flowStats())
const alerts = computed(() => danglingAlerts())

const doneCount = computed(() => BANK_FLOWS.filter((f) => f.state === RECON_STATES.written).length)
const pendingWithCandidates = computed(() => pendingCandidates.value.length)
const pendingWithCandidatesAmount = computed(() => pendingCandidates.value.reduce((s, f) => s + f.amount, 0))
/** 待核销且有候选的流水 (原站口径: 待付款结算单才进候选池) */
const pendingCandidates = computed(() => BANK_FLOWS.filter((f) => f.state === RECON_STATES.toWrite && writeOffCandidates(f).length > 0))
const unsortedRows = computed(() => BANK_FLOWS.filter((f) => f.state === RECON_STATES.toWrite && !f.detailNode && !f.source))

const statItems = computed<KpiStripItem[]>(() => [
  { label: '待核销（有候选）', value: pendingWithCandidates.value, subs: [money(pendingWithCandidatesAmount.value)] },
  { label: '未归类池', value: st.value.unsortedCount },
  { label: '核销悬空告警', value: alerts.value.length, tone: 'down' },
  { label: '已核销', value: doneCount.value },
])

function exportWriteoff(): void {
  // 行拼装本页自理, 跟随「待核销·有候选 / 未归类池」激活的表头筛选与排序
  let expenseRows = BANK_FLOWS.filter((f) => f.dir === FLOW_DIRS.expense)
  if (candFilter.hasActiveColFilters.value) {
    expenseRows = filterTableRows(expenseRows, candCols, candFilter.colFilters.value)
  }
  if (poolFilter.hasActiveColFilters.value) {
    expenseRows = filterTableRows(expenseRows, poolCols, poolFilter.colFilters.value)
  }
  if (candFilter.sort.value.key && candFilter.sort.value.dir) {
    expenseRows = sortTableRows(expenseRows, candCols, candFilter.sort.value)
  } else if (poolFilter.sort.value.key && poolFilter.sort.value.dir) {
    expenseRows = sortTableRows(expenseRows, poolCols, poolFilter.sort.value)
  }
  const rows: (string | number)[][] = expenseRows.map((f) => [f.date, money(f.amount), f.payer, f.summary, f.state, f.writeOffTo || '', f.proj ? (f.projName || f.proj) : '', f.matchNote || ''])
  downloadCsv('核销台账.csv', [['交易日期', '金额', '对方户名', '摘要', '流水状态', '关联单据', '项目归属', '核销备注'], ...rows].map((r) => r.map((v) => `"${String(v).replaceAll('"', '""')}"`).join(',')).join('\n'))
  toast('已导出 核销台账.csv')
}
// 表底分页 (F151: 未归类池 SRC Bank.vue:739; 「待核销·有候选」本仓重设计分段 0923-2#11; 档位统一 [10,20,50] 默认 20, 原 12/页 非标准档退役 —— 刀3批1 ProjDailyTab 先例)
const { page: candPage, pageSize: candPageSize } = usePager(() => pendingCandidates.value)
const { page: poolPage, pageSize: poolPageSize } = usePager(() => unsortedRows.value)
const { page: alertPage, pageSize: alertPageSize } = usePager(() => alerts.value)

// —— 列表 (OaTable 刀3批3: 三表迁统一壳; 悬空告警原无分页迁后带统一分页) ——
/** 悬空告警行 (模板 rowKey 也要引, 收具名类型 —— 模板属性里写不开对象类型字面量) */
type DanglingAlert = ReturnType<typeof danglingAlerts>[number]

const alertCols: OaCol<DanglingAlert>[] = [
  { key: 'kind', title: '类型', type: 'badge', filterType: 'enum', text: (a) => a.kind, tone: () => 'down' },
  { key: 'docId', title: '单据', filterType: 'text', tdClass: 'font-mono text-[12.5px]' },
  { key: 'target', title: '对象', filterType: 'enum', tdClass: 'text-[12.5px]' },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', text: (a) => money(a.amount), filterValue: (a) => a.amount, sortValue: (a) => a.amount },
  { key: 'payAt', title: '打款日', filterType: 'date', tdClass: 'text-[12.5px]' },
  { key: 'days', title: '已过天数', num: true, filterType: 'num', tdClass: 'font-semibold text-down text-[12.5px]', text: (a) => `${a.days} 天`, filterValue: (a) => a.days, sortValue: (a) => a.days },
]

const NC = 'text-[12.5px]'
const candCols: OaCol<BankFlow>[] = [
  { key: 'date', title: '交易日期', filterType: 'date', tdClass: NC },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', text: (f) => money(f.amount), filterValue: (f) => f.amount, sortValue: (f) => f.amount },
  { key: 'payer', title: '对方户名', filterType: 'enum', tdClass: NC },
  { key: 'summary', title: '摘要', filterType: 'text', tdClass: NC },
  { key: 'op', title: '候选', type: 'actions', acts: () => (auth.hasPoint(PT['flow.match']) ? [{ k: 'cand', t: '候选', icon: 'users' }] : []) },
]

function onCandAct(f: BankFlow, k: string): void {
  if (k === 'cand') emit('write-off', f)
}

const poolCols: OaCol<BankFlow>[] = [
  { key: 'date', title: '交易日期', filterType: 'date', tdClass: NC },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', text: (f) => money(f.amount), filterValue: (f) => f.amount, sortValue: (f) => f.amount },
  { key: 'payer', title: '对方户名', filterType: 'enum', tdClass: NC },
  { key: 'summary', title: '摘要', filterType: 'text', tdClass: NC },
  { key: 'stuck', title: '滞留', filterable: false, sortable: false, tdClass: 'text-[12.5px] text-ink-3', text: () => '—' },
]

const alertFilter = useTableHeaderFilter(() => alerts.value, () => alertCols)
const candFilter = useTableHeaderFilter(() => pendingCandidates.value, () => candCols)
const poolFilter = useTableHeaderFilter(() => unsortedRows.value, () => poolCols)

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'bank-export-writeoff', label: '导出核销台账', onClick: exportWriteoff },
]))
</script>
<template>
  <div
  
    class="mt-5 space-y-5"
  >
    <div
      v-if="!hasTopbarActions"
      class="flex justify-end"
    >
      <button
        class="btn sm"
        @click="exportWriteoff"
      >
        导出核销台账
      </button>
    </div>
    <KpiStrip :items="statItems" />

    <div class="card card-pad flex min-h-0 flex-col">
      <div class="flex-none text-[15px] font-bold text-ink">
        核销悬空告警（{{ alerts.length }}）
      </div>
      <OaTable
        v-model:page="alertPage"
        v-model:page-size="alertPageSize"
        v-model:col-filters="alertFilter.colFilters.value"
        v-model:sort="alertFilter.sort.value"
        header-filter
        class="mt-3"
        :cols="alertCols"
        :rows="alertFilter.filteredRows.value"
        :facet-loader="alertFilter.facetLoader"
        :conflict-cols="alertFilter.conflictCols.value"
        :filter-epoch="alertFilter.filterEpoch.value"
        :row-key="(a: DanglingAlert) => a.docId"
        empty-text="没有悬空的付款 —— 打款都核销上了"
      />
    </div>

    <div class="card card-pad flex min-h-0 flex-col">
      <div class="flex-none text-[15px] font-bold text-ink">
        待核销 · 有候选
      </div>
      <OaTable
        v-model:page="candPage"
        v-model:page-size="candPageSize"
        v-model:col-filters="candFilter.colFilters.value"
        v-model:sort="candFilter.sort.value"
        header-filter
        class="mt-3"
        :cols="candCols"
        :rows="candFilter.filteredRows.value"
        :facet-loader="candFilter.facetLoader"
        :conflict-cols="candFilter.conflictCols.value"
        :filter-epoch="candFilter.filterEpoch.value"
        :row-key="(f: BankFlow) => f.id"
        empty-text="没有等待确认的流水"
        @act="onCandAct"
      >
        <template #empty>
          <div class="text-[13px] font-semibold text-ink">
            没有等待确认的流水
          </div>
          <p class="mt-1 text-[12px] text-ink-3">
            所有有候选的支出流水都已核销
          </p>
        </template>
      </OaTable>
    </div>

    <div class="card card-pad flex min-h-0 flex-col">
      <div class="flex-none text-[15px] font-bold text-ink">
        未归类池
      </div>
      <OaTable
        v-model:page="poolPage"
        v-model:page-size="poolPageSize"
        v-model:col-filters="poolFilter.colFilters.value"
        v-model:sort="poolFilter.sort.value"
        header-filter
        class="mt-3"
        :cols="poolCols"
        :rows="poolFilter.filteredRows.value"
        :facet-loader="poolFilter.facetLoader"
        :conflict-cols="poolFilter.conflictCols.value"
        :filter-epoch="poolFilter.filterEpoch.value"
        :row-key="(f: BankFlow) => f.id"
        empty-text="未归类池是空的"
      >
        <template #empty>
          <div class="text-[13px] font-semibold text-ink">
            未归类池是空的
          </div>
          <p class="mt-1 text-[12px] text-ink-3">
            每一笔支出都找到了归属
          </p>
        </template>
      </OaTable>
    </div>
  </div>
</template>
