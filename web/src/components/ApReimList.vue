<script setup lang="ts">
// 报销只读一览 (2026-10-14 自 views/ap/index.vue 抽出, A4 巨页拆分):
// 发起/审批/付款在「报销管理」—— 本页只读; 取数直读 REIMBURSEMENTS, 派生列(项目名/用途/备注拼单号)就地现算。
// 刀3批4 迁 OaTable: 两列排序受控键仍走 useSort 单源, foot 合计按筛选全量自算; 分页 10/页 [10,20,50] 原本标准档照留。
import { computed, markRaw, ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'
import { Wallet } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { centsSum } from '@/biz/money'
import { expNodeName, REIMBURSEMENTS, type Reimbursement } from '@/data/reimbursements'
import { projName } from '@/data/settles'
import {
  apStateTone,
} from '@/biz/settle';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import { REIM_FEE_TYPES } from '@/biz/state-texts.gen';
import { REIM_STATES } from '@/biz/state-texts.gen';
import { money, moneyMax as money0 } from '@/utils/format'

const STATE_ORDER: Record<string, number> = { 待付款: 0, 待打款: 0, 支付成功: 1, 已付款: 1, 打款成功: 1 }
function stateRank(s: string): number {
  return STATE_ORDER[s] ?? 2
}
const reimKw = ref('')
const reimPage = shallowRef(1)
const reimPageSize = shallowRef(20)
// 派生列: 关联项目取项目档案名、用途取支出分类树节点名、网银备注=打款备注 + 单号
const reimRows = computed(() =>
  REIMBURSEMENTS.map((r) => ({
    ...r,
    projLabel: r.proj ? projName(r.proj) : '',
    nodeLabel: r.node ? expNodeName(r.node) : '',
    note: r.payNote ? `${r.payNote} ${r.id}` : '',
  })),
)
const reimBaseRows = computed(() => {
  const rows = [...reimRows.value]
  if (!reimKw.value.trim()) return rows
  const q = reimKw.value.trim().toLowerCase()
  return rows.filter((r) => [r.id, r.person, r.reason].some((v) => String(v).toLowerCase().includes(q)))
})

// 统计带口径 = 全量报销单，不随搜索/状态筛选变
const reimStrip = computed<KpiStripItem[]>(() => {
  const rows = reimRows.value
  const sum = (rs: typeof rows): number => centsSum(rs.map((r) => r.amount))
  const wait = rows.filter((r) => r.state === BILL_KEYS.pay)
  return [
    { label: '本期报销合计', value: money0(sum(rows)), unit: '元', subs: [`${rows.length} 笔`], icon: markRaw(Wallet) },
    { label: '待打款', value: money0(sum(wait)), unit: '元', subs: [`${wait.length} 笔已批待付`], icon: markRaw(Wallet), iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
    { label: '已付款', value: money0(sum(rows.filter((r) => r.state === REIM_STATES.paid))), unit: '元', icon: markRaw(Wallet), iconSoft: 'bg-info-soft', iconText: 'text-info' },
  ]
})

/** 11 列表 (ADR 0018 表头合并排序筛选): 费用类型/状态徽标 tone 随 biz 单源 */
const reimCols: OaCol<(typeof reimRows.value)[number]>[] = [
  { key: 'id', title: '报销单号', width: 'w-[84px]', strong: true, filterType: 'text' },
  { key: 'person', title: '报销人', width: 'w-[56px]', filterType: 'enum' },
  { key: 'dept', title: '部门', width: 'w-[52px]', filterType: 'enum', text: (r) => r.dept || '—', filterValue: (r) => r.dept || '' },
  { key: 'reason', title: '事由', width: 'w-[120px]', filterType: 'text', tdClass: 'leading-[1.6]' },
  { key: 'feeType', title: '费用类型', width: 'w-[96px]', type: 'badge', filterType: 'enum', tone: (r) => (r.feeType === REIM_FEE_TYPES.proj ? 'info' : 'plain'), text: (r) => r.feeType || REIM_FEE_TYPES.nonProj },
  { key: 'projLabel', title: '关联项目', width: 'w-[80px]', filterType: 'enum', filterValue: (r) => r.projLabel || '' },
  { key: 'nodeLabel', title: '用途（细目）', width: 'w-[80px]', filterType: 'enum', filterValue: (r) => r.nodeLabel || '未定档' },
  { key: 'note', title: '网银打款备注', width: 'w-[100px]', filterType: 'text', filterValue: (r) => r.note || '' },
  { key: 'amount', title: '金额（元）', width: 'w-[74px]', num: true, strong: true, filterType: 'num', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'state', title: '状态', width: 'w-[105px]', type: 'badge', filterType: 'enum', tone: (r) => apStateTone(r.state), sortValue: (r) => stateRank(r.state) },
  { key: 'payAt', title: '打款日期', width: 'w-[66px]', filterType: 'date', text: (r) => (r.payAt ? r.payAt.slice(0, 10) : '—'), filterValue: (r) => (r.payAt ? r.payAt.slice(0, 10) : ''), sortValue: (r) => (r.payAt ? r.payAt.slice(0, 10) : '') },
]

const {
  colFilters,
  sort,
  filteredRows: reimFiltered,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => reimBaseRows.value, () => reimCols, {
  topFilterKey: () => reimKw.value,
})

const reimTotal = computed(() => centsSum(reimFiltered.value.map((r) => r.amount)))

function clearReimFilters(): void {
  reimKw.value = ''
  clearColFilters()
}
type ReimListRow = Reimbursement & { projLabel: string, nodeLabel: string, note: string }
</script>

<template>
  <KpiStrip
    class="flex-none"
    :items="reimStrip"
  />

  <div class="flex min-h-0 flex-1 flex-col">
    <div class="mb-3 flex items-start justify-between gap-3">
      <div class="text-[13.5px] font-bold text-ink">
        报销单一览
      </div>
      <RouterLink
        class="btn primary sm shrink-0"
        to="/reim"
      >
        前往报销管理
      </RouterLink>
    </div>
    <!-- 一卡两段 (ADR 0018 表头合并排序筛选): 全局搜索 + 合并胶囊 + 清空全部 -->
    <ListPane
      v-model:search="reimKw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="reimPage"
      v-model:page-size="reimPageSize"
      header-filter
      search-enabled
      search-placeholder="搜索报销单号 / 报销人 / 事由…"
      :cols="reimCols"
      :rows="reimFiltered"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: ReimListRow) => r.id"
      empty-text="还没有报销单"
      @reset="clearReimFilters"
    >
      <template #cell-projLabel="{ row }">
        <span
          v-if="row.projLabel"
          class="text-ink-2"
        >{{ row.projLabel }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-nodeLabel="{ row }">
        <span
          v-if="row.nodeLabel"
          class="text-ink-2"
        >{{ row.nodeLabel }}</span>
        <span
          v-else
          class="text-ink-3"
        >未定档</span>
      </template>
      <template #cell-note="{ row }">
        <span
          v-if="row.note"
          class="text-[12.5px] text-ink-2"
        >{{ row.note }}</span>
        <span
          v-else
          class="text-ink-3"
        >未定档</span>
      </template>
      <template #foot>
        <tr class="border-t-2 border-line font-bold text-ink">
          <td colspan="8">
            合计
          </td>
          <td class="num">
            {{ money(reimTotal) }}
          </td>
          <td colspan="2" />
        </tr>
      </template>
    </ListPane>
  </div>
</template>
