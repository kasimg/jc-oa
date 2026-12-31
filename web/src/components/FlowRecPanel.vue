<script setup lang="ts">
// 审批记录面板 — 固定流程目录 SYS_FLOWS + 可配引擎实例合并流转留痕, 时间倒序;
// 升级为表头单入口合并排序筛选 + 单行极简顶栏 (全局搜索 + 「只看我经手的」快捷开关),
// 导出严格跟随当前生效的顶栏开关与表头交叉筛选结果。
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { FLOW_LOGS, SYS_FLOWS } from '@/data/system'
import { FLOW_INSTS, ensureFlowBoot, flowRecCsv, flowRecOperator, instLogs, type FlowInstLog } from '@/data/flows'
import { sessionName } from '@/utils/format'
import { downloadCsv } from '@/utils/csv'
import { toast } from '@/stores/toast'

const router = useRouter()

const FLOW_REC_SCOPES = [
  { key: 'all', label: '全部记录', shortLabel: '全部' },
  { key: 'mine', label: '只看我经手的', shortLabel: '我经手' },
]

const all = computed<FlowInstLog[]>(() => {
  const rows: FlowInstLog[] = []
  for (const f of SYS_FLOWS) {
    for (const l of FLOW_LOGS[f.name] ?? []) rows.push({ ...l, flow: f.name })
  }
  for (const i of FLOW_INSTS) {
    for (const l of instLogs(i)) rows.push({ ...l, flow: i.formName })
  }
  rows.sort((x, y) => y.at.localeCompare(x.at))
  return rows
})

const onlyMine = shallowRef(false)
const keyword = ref('')

const baseRows = computed(() => {
  const q = keyword.value.trim()
  return all.value.filter((r) => {
    if (onlyMine.value && r.by !== sessionName()) return false
    if (!q) return true
    return r.doc.includes(q) || r.node.includes(q) || r.by.includes(q)
      || (r.acct ?? '').includes(q) || r.note.includes(q)
  })
})

const page = shallowRef(1)
const pageSize = shallowRef(20)
const recActs = (): OaRowAct[] => [{ k: 'view', t: '查看', icon: 'eye' }]
const recCols: OaCol<FlowInstLog>[] = [
  { key: 'at', title: '时间', width: 'w-[84px]', filterType: 'date', tdClass: 'text-ink-2' },
  { key: 'flow', title: '流程', width: 'w-[104px]', filterType: 'enum' },
  { key: 'doc', title: '单据', width: 'w-[248px]', filterType: 'text', tdClass: 'max-w-[248px] font-semibold text-ink' },
  { key: 'node', title: '节点', width: 'w-[100px]', filterType: 'enum', tdClass: 'text-ink-2' },
  { key: 'act', title: '操作', width: 'w-[70px]', filterType: 'enum' },
  { key: 'operator', title: '操作人', width: 'w-[90px]', filterType: 'enum', text: (r) => flowRecOperator(r), tdClass: 'text-ink-2' },
  { key: 'note', title: '意见', width: 'w-[216px]', filterType: 'text', tdClass: 'max-w-[216px] text-ink-3' },
  { key: 'acts', title: '查看', type: 'actions', width: 'w-[64px]', acts: recActs },
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => recCols, {
  topFilterKey: () => [onlyMine.value, keyword.value],
})

function onRecAct(r: FlowInstLog, key: string): void {
  if (key === 'view') void router.push(viewRoute(r))
}

function clearFilters(): void {
  onlyMine.value = false
  keyword.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: FLOW_REC_SCOPES,
  activeScope: onlyMine.value ? 'mine' : 'all',
  onSelectScope: (key: string) => {
    if (key === 'all' || key === 'mine') onlyMine.value = key === 'mine'
  },
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索单据 / 节点 / 操作人 / 意见…',
  onUpdateSearch: (v: string) => { keyword.value = v },
  cols: recCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilters,
})))

function viewRoute(r: FlowInstLog): string {
  if (/^SA\d/.test(r.doc) || /^SB\d/.test(r.doc)) return '/settle'
  if (r.doc.startsWith('BXMU')) return '/reim'
  if (r.doc.startsWith('FA-')) return '/approval'
  const byFlow: Record<string, string> = {
    供应商变更: '/suppliers', 供应商合同: '/suppliers', 项目交接: '/projects',
    请假: '/mine', 考勤月报: '/mine', 工资条: '/mine',
  }
  return byFlow[r.flow] ?? '/approval'
}

/** 导出 = 当前生效条件下的全部记录 (跨页), 列与页面表格同源 */
function exportRecs(): void {
  downloadCsv('审批记录.csv', flowRecCsv(filteredRows.value))
  toast('已导出 审批记录.csv')
}
defineExpose({ exportRecs })

onMounted(() => { void ensureFlowBoot() })
</script>

<template>
  <DataLoadBanner
    tag="flows"
    :retry="() => void ensureFlowBoot()"
  />

  <ListPane
    v-model:search="keyword"
    v-model:col-filters="colFilters"
    v-model:sort="sort"
    v-model:page="page"
    v-model:page-size="pageSize"
    :hide-top-bar="hasFilterRail"
    header-filter
    search-enabled
    search-placeholder="搜索单据 / 节点 / 操作人 / 意见…"
    :has-extra-active="onlyMine"
    :cols="recCols"
    :rows="filteredRows"
    :facet-loader="facetLoader"
    :conflict-cols="conflictCols"
    :filter-epoch="filterEpoch"
    min-width="min-w-[976px]"
    empty-text="没有匹配的流转记录"
    @reset="clearFilters"
    @act="onRecAct"
  >
    <template
      v-if="!hasFilterRail"
      #top-left
    >
      <button
        type="button"
        class="h-9 cursor-pointer rounded-[9px] border px-3 text-[12.5px] transition-colors"
        :class="onlyMine ? 'border-accent bg-accent-soft font-semibold text-accent' : 'border-line bg-bg text-ink-2 hover:text-ink'"
        @click="onlyMine = !onlyMine"
      >
        只看我经手的
      </button>
    </template>
    <template #cell-flow="{ row }">
      <span class="tag-chip">{{ row.flow }}</span>
    </template>
    <template #cell-doc="{ row }">
      <div
        v-oa-tip="row.doc"
        class="truncate"
      >
        {{ row.doc }}
      </div>
    </template>
    <template #cell-act="{ row }">
      <span class="inline-flex items-center gap-1.5 text-ink-2">
        <span
          class="h-[7px] w-[7px] shrink-0 rounded-full"
          :class="row.act === '通过' ? 'bg-up' : row.act === '驳回' ? 'bg-down' : 'border border-line bg-bg'"
        />{{ row.act }}
      </span>
    </template>
    <template #cell-note="{ row }">
      <div
        v-oa-tip="row.note"
        class="truncate"
      >
        {{ row.note }}
      </div>
    </template>
  </ListPane>
</template>
