<script setup lang="ts">
// 供应商详情·项目参与记录页签 (2026-11-01 自 views/supplier/index.vue 抽出, 巨页续拆批次2):
// 系统自动汇总表 (F20): 参与期间/累计现算 + 合计行; 完成量由日报派生 (biz/daily)。
// 列表壳 OaTable (列表控件统一刀3批2): 表底合计迁 foot 插槽 (合计按全量自算语义归页面); 无分页迁后带统一分页。
import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import OaActiveFilterBar from '@/components/OaActiveFilterBar.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { PROJECTS, type Project } from '@/data/projects'
import {
  applyTotal,
} from '@/biz/settle';
import { APPLY_STATES } from '@/biz/state-texts.gen';
import { SETTLE_APPLIES } from '@/data/settles'
import { intFmt, money } from '@/utils/format'
import { dailyDoneMap, partyDoneItems } from '@/biz/daily'

const props = defineProps<{ id: string }>()
const id = props.id
const router = useRouter()

/** 整行进详情 (名称列链接退役, 页面模板统一线刀3): 点行进项目详情, 目标路由不变 */
function goProj(r: ProjLogRow): void {
  void router.push(`/project/${r.projId}`)
}

/** 参与期间: 首末日报日期, 没有日报退回结算周期月, 都没有则 — */
function projPeriod(p: Project, supId: string): string {
  const dates = (p.daily ?? []).filter((d) => d.sup === supId).map((d) => d.date).sort()
  const first = dates[0]
  if (first) return first === dates[dates.length - 1] ? first : `${first} ~ ${dates[dates.length - 1]}`
  const months = SETTLE_APPLIES.filter((a) => a.sup === supId && a.proj === p.id && a.state !== APPLY_STATES.draft).map((a) => a.month).sort()
  const m0 = months[0]
  if (m0) return m0 === months[months.length - 1] ? m0 : `${m0} ~ ${months[months.length - 1]}`
  return '—'
}

interface ProjLogRow { projId: string, projName: string, tags: string[], period: string, doneQty: number, settledAmount: number }
/** 项目参与记录: 该供应商在每个参与项目上一行(系统自动汇总, 累计结算只计已结算申请) */
const projLogRows = computed<ProjLogRow[]>(() => {
  const out: ProjLogRow[] = []
  for (const p of PROJECTS) {
    const party = p.parties.find((q) => q.sup === id)
    if (!party) continue
    const doneQty = partyDoneItems(party, dailyDoneMap(p)).reduce((s, i) => s + i.done, 0)
    const settledAmount = SETTLE_APPLIES
      .filter((a) => a.sup === id && a.proj === p.id && a.state === APPLY_STATES.done)
      .reduce((s, a) => s + applyTotal(a), 0)
    out.push({ projId: p.id, projName: p.name, tags: p.tags, period: projPeriod(p, id), doneQty, settledAmount })
  }
  return out
})
const page = shallowRef(1)
const pageSize = shallowRef(20)
const tableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)
const projLogCols: OaCol<ProjLogRow>[] = [
  { key: 'projName', title: '项目名称', filterType: 'text', filterValue: (r) => r.projName, sortValue: (r) => r.projName },
  { key: 'tags', title: '项目标签', filterType: 'multi', filterValues: (r) => r.tags, text: (r) => (r.tags.length ? r.tags.join(' · ') : '—') },
  { key: 'period', title: '参与期间', num: true, filterType: 'text', filterValue: (r) => (r.period === '—' ? '' : r.period), sortValue: (r) => (r.period === '—' ? '' : r.period) },
  { key: 'doneQty', title: '累计已完成量', num: true, strong: true, filterType: 'num', filterValue: (r) => r.doneQty, sortValue: (r) => r.doneQty, text: (r) => intFmt(r.doneQty) },
  { key: 'settledAmount', title: '累计结算金额', num: true, filterType: 'num', filterValue: (r) => r.settledAmount, sortValue: (r) => r.settledAmount, text: (r) => money(r.settledAmount) },
]

const {
  colFilters,
  sort,
  filteredRows: filteredProjLogRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => projLogRows.value, () => projLogCols)

const projLogTotal = computed(() => ({
  done: filteredProjLogRows.value.reduce((s, r) => s + r.doneQty, 0),
  amount: filteredProjLogRows.value.reduce((s, r) => s + r.settledAmount, 0),
}))

function removeColFilter(key: string): void {
  const next = { ...colFilters.value }
  delete next[key]
  colFilters.value = next
}
</script>

<template>
  <div class="card mt-4">
    <div class="flex flex-wrap items-center justify-between gap-2 px-[18px] pb-2 pt-4">
      <div class="text-[15px] font-bold">
        项目参与记录
      </div>
      <OaActiveFilterBar
        :cols="projLogCols as OaCol<unknown>[]"
        :col-filters="colFilters"
        :conflict-cols="conflictCols"
        @open="(k, el) => tableRef?.openColFilter?.(k, el)"
        @remove="removeColFilter"
        @clear-all="clearColFilters"
      />
    </div>
    <div class="border-t border-line">
      <OaTable
        ref="tableRef"
        v-model:page="page"
        v-model:page-size="pageSize"
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        header-filter
        :show-inline-filter-bar="false"
        :cols="projLogCols"
        :rows="filteredProjLogRows"
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :row-key="(r: ProjLogRow) => r.projId"
        :row-click="goProj"
        empty-text="暂无参与记录 —— 该供应商还没有被加入任何项目"
        @clear-all="clearColFilters"
      >
        <template #cell-projName="{ row }">
          <!-- 名称不做链接: 整行点击进项目详情 -->
          <strong class="font-semibold">{{ row.projName }}</strong>
          <div class="mt-0.5 text-[11.5px] text-ink-3">
            {{ row.projId }}
          </div>
        </template>
        <template #foot>
          <tr v-if="filteredProjLogRows.length">
            <td
              colspan="3"
              class="font-bold text-ink"
            >
              合计
            </td>
            <td class="num font-bold text-ink">
              {{ intFmt(projLogTotal.done) }}
            </td>
            <td class="num font-bold text-ink">
              {{ money(projLogTotal.amount) }}
            </td>
          </tr>
        </template>
      </OaTable>
    </div>
  </div>
</template>
