<script setup lang="ts">
// 经营总览 /operating (operating-accounts ticket 09) — 经营看板联动页:
// 同一筛选状态驱动四段指标卡、趋势/排名图表、明细表格与服务端同口径导出;
// 支持列排序、行展开、环比/同比对比、金额下钻到业务明细与原始单据、URL/KeepAlive 恢复期间筛选与滚动;
// 个人常用视图按会话用户隔离保存 (服务端 V389); 权限/项目范围/字段脱敏由服务端裁好, hiddenColumns 驱动隐列.
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Download, RefreshCw, Save, Trash2 } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OverviewTable from './OverviewTable.vue'
import AnalysisTable from './AnalysisTable.vue'
import OaSelect from '@/components/OaSelect.vue'
import DrillDrawer from './DrillDrawer.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/stores/toast'
import { PT } from '@/permPoints'
import { tableFilterPayload, type ColumnFilterMap, type TableSortState } from '@/biz/tableFilter'
import { moneyText } from '@/utils/format'
import {
  OPERATING_ANALYSIS_ROWS, OPERATING_HIDDEN, OPERATING_ROWS, OPERATING_SUMMARY,
  OPERATING_TREND_ROWS, OPERATING_VIEWS, defaultOperatingFilters, deleteOperatingView,
  exportOperatingXlsx, loadOperatingAnalysis, loadOperatingOverview, loadOperatingSummary,
  loadOperatingTrend, loadOperatingViews, operatingFiltersFromQuery, operatingFiltersToQuery,
  saveOperatingView, type OperatingAnalysisRow, type OperatingFilters, type OperatingProjectRow,
} from '@/data/operating'
import {
  KPI_GROUPS, OPERATING_COMPARE_OPTIONS, OPERATING_METRICS, OPERATING_PERIOD_OPTIONS,
  OPERATING_STATE_OPTIONS, OPERATING_TABS, amountNumber, analysisMetricValue,
  defaultMetricForTab, isHidden, metricHidden, metricLabel, operatingMoney, overviewMetricValue,
  rankingRows, summaryFieldValue, tabOf, trendSeries,
} from '@/biz/operating'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const filters = reactive<OperatingFilters>(operatingFiltersFromQuery(route.query as Record<string, unknown>))
const initialTab = typeof route.query.tab === 'string'
  && OPERATING_TABS.some((t) => t.key === route.query.tab) ? String(route.query.tab) : 'overview'
const tab = ref(initialTab)
const overviewColFilters = ref<ColumnFilterMap>({})
const overviewSort = ref<TableSortState>({ key: '', dir: '' })
const analysisColFilters = ref<ColumnFilterMap>({})
const analysisSort = ref<TableSortState>({ key: '', dir: '' })
const metric = ref(typeof route.query.metric === 'string' && route.query.metric
  ? route.query.metric : defaultMetricForTab(initialTab, []))
const compare = ref<'prev' | 'yoy' | ''>(
  route.query.compare === 'prev' || route.query.compare === 'yoy' ? route.query.compare : '')
const selectedViewId = ref('')
const viewOpts = computed(() => [{ v: '', t: '选择个人视图' }, ...OPERATING_VIEWS.map((v) => ({ v: v.id, t: v.name }))])
const viewName = ref('')

const isAnalysis = computed(() => tabOf(tab.value).analysis)
const activeHidden = computed(() => (isAnalysis.value ? OPERATING_HIDDEN.analysis : OPERATING_HIDDEN.overview))
const summary = computed(() => OPERATING_SUMMARY.value)
const visibleMetrics = computed(() => OPERATING_METRICS.filter((m) => !metricHidden(activeHidden.value, m.key)))
const metricOptions = computed(() => visibleMetrics.value.map((m) => ({ v: m.key, t: m.label })))

function syncUrl(): void {
  if (route.name !== 'operating') return
  const query: Record<string, string> = { ...operatingFiltersToQuery(filters), tab: tab.value }
  if (metric.value) query.metric = metric.value
  if (compare.value) query.compare = compare.value
  void router.replace({ path: route.path, query }).catch(() => {})
}

async function reloadAll(): Promise<void> {
  const f = { ...filters }
  const t = tabOf(tab.value)
  const trendMetric = metric.value || 'projectReceivable'
  await Promise.all([
    loadOperatingSummary(f),
    loadOperatingOverview(f),
    loadOperatingTrend(f, t.analysis ? t.dimension : 'project', trendMetric),
    isAnalysis.value ? loadOperatingAnalysis(f, t.view, t.dimension, trendMetric) : Promise.resolve(),
    loadOperatingViews(),
  ])
}

// 同一 tick 内多个筛选/页签/指标变更合并为一次全区域刷新 (reqSeq 丢弃过期响应)
let reloadQueued = false
function scheduleReload(): void {
  if (reloadQueued) return
  reloadQueued = true
  void Promise.resolve().then(() => {
    reloadQueued = false
    return reloadAll()
  })
}

useKeepAliveRefresh(() => {
  void reloadAll()
})

watch(filters, () => {
  syncUrl()
  scheduleReload()
}, { deep: true })

watch(tab, () => {
  metric.value = defaultMetricForTab(tab.value, activeHidden.value)
  if (!tabOf(tab.value).analysis) compare.value = ''
  syncUrl()
  scheduleReload()
})

watch(metric, () => {
  syncUrl()
  scheduleReload()
})

watch(compare, () => {
  syncUrl()
})

watch(activeHidden, () => {
  if (!visibleMetrics.value.some((m) => m.key === metric.value)) {
    metric.value = defaultMetricForTab(tab.value, activeHidden.value)
  }
})

function resetFilters(): void {
  Object.assign(filters, defaultOperatingFilters())
}

function kpiValue(field: string): string {
  return isHidden(OPERATING_HIDDEN.overview, field) ? '' : summaryFieldValue(summary.value, field)
}

const trendPoints = computed(() => metricHidden(OPERATING_HIDDEN.analysis, metric.value)
  ? [] : trendSeries(OPERATING_TREND_ROWS, metric.value))
const trendMax = computed(() => Math.max(1, ...trendPoints.value.map((p) => Math.abs(p.value))))
function trendHeight(value: number): string {
  return `${Math.max(12, Math.round(Math.abs(value) / trendMax.value * 100))}%`
}

const overviewRanking = computed(() => {
  if (metricHidden(OPERATING_HIDDEN.overview, metric.value)) return []
  return [...OPERATING_ROWS].sort((a, b) => {
    const va = amountNumber(overviewMetricValue(a, metric.value))
    const vb = amountNumber(overviewMetricValue(b, metric.value))
    if (va === null && vb === null) return a.proj.localeCompare(b.proj)
    if (va === null) return 1
    if (vb === null) return -1
    return vb - va
  }).slice(0, 10)
})
const analysisRanking = computed(() => metricHidden(OPERATING_HIDDEN.analysis, metric.value)
  ? [] : rankingRows(OPERATING_ANALYSIS_ROWS, metric.value))
const rankingMax = computed(() => {
  const nums = isAnalysis.value
    ? analysisRanking.value.map((r) => Math.abs(amountNumber(analysisMetricValue(r, metric.value)) ?? 0))
    : overviewRanking.value.map((r) => Math.abs(amountNumber(overviewMetricValue(r, metric.value)) ?? 0))
  return Math.max(1, ...nums)
})

interface DrillContext {
  project?: string
  customer?: string
  supplier?: string
  industry?: string
  owner?: string
  label?: string
}
const drill = reactive<{ open: boolean; metric: string; metricTitle: string; context: DrillContext }>({
  open: false, metric: '', metricTitle: '', context: {},
})
const drillPeriod = computed(() => {
  const s = summary.value
  if (s && s.from && s.to) return { from: s.from, to: s.to }
  if (filters.periodType === 'custom') return { from: filters.from, to: filters.to }
  if (filters.periodType === 'project') return { from: '', to: '' }
  return { from: filters.month, to: filters.month }
})

function openDrill(field: string, label: string, ctx: DrillContext = {}): void {
  drill.metric = field
  drill.metricTitle = label
  drill.context = { ...ctx }
  drill.open = true
}

function drillOverview(row: OperatingProjectRow, field: string, label: string): void {
  openDrill(field, label, { project: row.proj, label: row.projectName || row.proj })
}

function analysisContext(row: OperatingAnalysisRow): DrillContext {
  return {
    project: row.dimension === 'project' ? row.dimKey : (row.proj || ''),
    customer: row.dimension === 'customer' ? row.dimKey : '',
    supplier: row.dimension === 'supplier' ? row.dimKey : '',
    industry: row.dimension === 'industry' ? row.dimKey : '',
    owner: row.dimension === 'owner' ? row.dimKey : '',
    label: row.dimLabel,
  }
}

function drillAnalysis(row: OperatingAnalysisRow, field: string, label: string): void {
  openDrill(field, label, { ...analysisContext(row) })
}

function drillRankingOverview(row: OperatingProjectRow): void {
  drillOverview(row, metric.value, metricLabel(metric.value))
}

function drillRankingAnalysis(row: OperatingAnalysisRow): void {
  drillAnalysis(row, metric.value, metricLabel(metric.value))
}

async function saveNewView(): Promise<void> {
  try {
    const name = viewName.value.trim()
    if (!name) {
      toast('请填写视图名称', 'err')
      return
    }
    await saveOperatingView(name, { ...filters })
    await loadOperatingViews()
    const found = OPERATING_VIEWS.find((v) => v.name === name)
    if (found) selectedViewId.value = found.id
    toast('已保存个人视图')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

async function updateView(): Promise<void> {
  try {
    if (!selectedViewId.value) {
      toast('请先选择要更新/重命名的个人视图', 'err')
      return
    }
    const name = viewName.value.trim()
    if (!name) {
      toast('请填写视图名称', 'err')
      return
    }
    await saveOperatingView(name, { ...filters }, selectedViewId.value)
    await loadOperatingViews()
    toast('已更新个人视图')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

async function removeView(): Promise<void> {
  try {
    if (!selectedViewId.value) {
      toast('请先选择要删除的个人视图', 'err')
      return
    }
    await deleteOperatingView(selectedViewId.value)
    selectedViewId.value = ''
    viewName.value = ''
    toast('已删除个人视图')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

function selectView(id: string): void {
  selectedViewId.value = id
  const v = OPERATING_VIEWS.find((x) => x.id === id)
  if (!v) return
  viewName.value = v.name
  Object.assign(filters, v.filters)
}

async function exportCurrent(): Promise<void> {
  try {
    const t = tabOf(tab.value)
    const tableFilter = isAnalysis.value
      ? tableFilterPayload(analysisColFilters.value, analysisSort.value)
      : tableFilterPayload(overviewColFilters.value, overviewSort.value)
    const name = await exportOperatingXlsx(
      { ...filters },
      t.view,
      t.dimension,
      metric.value,
      tableFilter,
    )
    toast(`已导出 ${name}`)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

const summaryCountsText = computed(() => {
  const s = summary.value
  if (!s) return ''
  return [
    `项目 ${s.projectCount}`, `亏损 ${s.abnormalLossCount}`, `成本超预期 ${s.abnormalCostOverCount}`,
    `回款逾期 ${s.abnormalOverdueCount}`, `结算缺失 ${s.abnormalSettlementMissingCount}`,
    `约定期限内待收 ${s.pendingCollectionCount}`,
  ].join(' · ')
})

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'refresh', label: '刷新', icon: RefreshCw, onClick: () => { void reloadAll() } },
  ]
  if (auth.hasPoint(PT['operating.view'])) {
    items.unshift({ id: 'save-view', label: '保存视图', icon: Save, onClick: () => { void saveNewView() } })
  }
  if (auth.hasPoint(PT['operating.export'])) {
    items.unshift({ id: 'export', label: '导出', icon: Download, primary: true, onClick: () => { void exportCurrent() } })
  }
  return items
}))

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: OPERATING_TABS.map((t) => ({ key: t.key, label: t.label })),
  activeScope: tab.value,
  onSelectScope: (key) => { tab.value = key },
  sharedLabel: '筛选条件',
  onClearAll: resetFilters,
  sharedFilters: [
    {
      key: 'periodType',
      label: '统计期间',
      kind: 'select',
      value: filters.periodType,
      options: OPERATING_PERIOD_OPTIONS.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: (v) => { filters.periodType = v as typeof filters.periodType },
    },
    ...(filters.periodType === 'custom'
      ? [{
          key: 'range',
          label: '起止月份',
          kind: 'range' as const,
          value: filters.from,
          valueEnd: filters.to,
          placeholderStart: '开始月份',
          placeholderEnd: '结束月份',
          clearable: true,
          onUpdate: (v: string) => { filters.from = v },
          onUpdateEnd: (v: string) => { filters.to = v },
        }]
      : filters.periodType === 'month' || filters.periodType === 'quarter' || filters.periodType === 'year'
        ? [{
            key: 'month',
            label: '统计月份',
            kind: 'month' as const,
            value: filters.month,
            placeholder: '统计月份',
            clearable: true,
            onUpdate: (v: string) => { filters.month = v },
          }]
        : []),
    { key: 'project', label: '项目', kind: 'text', value: filters.project, placeholder: '项目编号/名称', clearable: true, onUpdate: (v) => { filters.project = v } },
    { key: 'customer', label: '客户', kind: 'text', value: filters.customer, placeholder: '客户编号/简称', clearable: true, onUpdate: (v) => { filters.customer = v } },
    { key: 'supplier', label: '供应商', kind: 'text', value: filters.supplier, placeholder: '供应商', clearable: true, onUpdate: (v) => { filters.supplier = v } },
    { key: 'industry', label: '行业', kind: 'text', value: filters.industry, placeholder: '行业', clearable: true, onUpdate: (v) => { filters.industry = v } },
    { key: 'owner', label: '负责人', kind: 'text', value: filters.owner, placeholder: '业务负责人', clearable: true, onUpdate: (v) => { filters.owner = v } },
    {
      key: 'accountingState',
      label: '核算状态',
      kind: 'select',
      value: filters.accountingState,
      clearable: true,
      placeholder: '全部',
      options: OPERATING_STATE_OPTIONS.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: (v) => { filters.accountingState = v },
    },
  ],
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="经营总览" />

    <DataLoadBanner
      tag="operatingSummary"
      :retry="() => void reloadAll()"
    />
    <DataLoadBanner
      tag="operatingOverview"
      :retry="() => void reloadAll()"
    />
    <DataLoadBanner
      tag="operatingAnalysis"
      :retry="() => void reloadAll()"
    />
    <DataLoadBanner
      tag="operatingTrend"
      :retry="() => void reloadAll()"
    />
    <DataLoadBanner
      tag="operatingViews"
      :retry="() => void loadOperatingViews()"
    />

    <!-- 统一筛选条: 任一筛选变更自动刷新卡片/图表/明细/导出 -->
    <div
      class="flex flex-wrap items-center gap-2"
      data-test="operating-filters"
    >
      <span class="ml-auto flex flex-wrap items-center gap-1.5">
        <input
          v-model="viewName"
          class="inp h-9 w-[150px]"
          placeholder="个人视图名称"
          data-test="view-name"
        >
        <span
          class="w-[160px]"
          data-test="view-select"
        >
          <OaSelect
            :model-value="selectedViewId"
            size="md"
            :options="viewOpts"
            placeholder="选择个人视图"
            aria-label="个人常用视图"
            @update:model-value="selectView"
          />
        </span>
        <button
          v-if="auth.hasPoint(PT['operating.view'])"
          class="btn ghost xs"
          type="button"
          data-test="view-update"
          @click="updateView"
        >
          更新/重命名
        </button>
        <button
          v-if="auth.hasPoint(PT['operating.view'])"
          class="btn ghost xs danger"
          type="button"
          data-test="view-delete"
          @click="removeView"
        >
          <Trash2 class="mr-1 h-3 w-3" />删除
        </button>
      </span>
    </div>

    <div
      v-if="isHidden(OPERATING_HIDDEN.overview, 'projectReceivable') || isHidden(OPERATING_HIDDEN.overview, 'projectBalance')"
      class="rounded-[10px] border border-line px-4 py-2 text-[12.5px] text-ink-3"
      data-test="restricted-hint"
    >
      当前身份仅可查看执行侧金额；客户侧金额、收入预估与项目利润已隐藏（不参与合计、下钻与导出）。
    </div>

    <!-- 四段指标卡 -->
    <div
      class="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-4"
      data-test="kpi-cards"
    >
      <div
        v-for="group in KPI_GROUPS"
        :key="group.title"
        class="card card-pad min-h-0"
      >
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          {{ group.title }}
        </div>
        <div class="grid grid-cols-2 gap-x-3 gap-y-2">
          <div
            v-for="card in group.cards"
            :key="card.key"
          >
            <div class="text-[11.5px] text-ink-3">
              {{ card.label }}
            </div>
            <button
              v-if="!isHidden(OPERATING_HIDDEN.overview, card.field) && kpiValue(card.field) !== ''"
              class="text-left text-[15px] font-bold tabular-nums text-accent hover:underline"
              type="button"
              :data-test="`kpi-${card.key}`"
              :title="`下钻查看 ${card.label} 来源`"
              @click="openDrill(card.field, card.label, {})"
            >
              {{ operatingMoney(kpiValue(card.field)) }}
            </button>
            <span
              v-else
              class="text-[15px] font-bold tabular-nums text-ink-3"
              :data-test="`kpi-${card.key}`"
            >—</span>
          </div>
        </div>
      </div>
    </div>

    <div
      class="flex flex-wrap items-center gap-3 text-[12.5px] text-ink-3"
      data-test="summary-strip"
    >
      <span data-test="summary-period">
        统计期间 {{ summary?.from || '—' }} ~ {{ summary?.to || '—' }}
        <span v-if="summary?.fullPeriod">（项目全周期）</span>
      </span>
      <span data-test="summary-forecast-scope">{{ summary?.forecastScope === 'full_period' ? '全期预估：项目全期，不逐月叠加' : '' }}</span>
      <span data-test="summary-counts">{{ summaryCountsText }}</span>
      <span
        v-if="!isHidden(OPERATING_HIDDEN.overview, 'overdueAmount')"
        data-test="summary-overdue-amount"
      >逾期金额 {{ operatingMoney(summary?.overdueAmount) }}</span>
    </div>

    <!-- 页签 + 指标/对比切换 -->
    <div class="flex flex-wrap items-center gap-2">
      <template v-if="!hasFilterRail">
        <button
          v-for="t in OPERATING_TABS"
          :key="t.key"
          type="button"
          class="btn sm"
          :class="tab === t.key ? '' : 'ghost'"
          :data-test="`tab-${t.key}`"
          @click="tab = t.key"
        >
          {{ t.label }}
        </button>
      </template>
      <div class="ml-auto flex flex-wrap items-center gap-2">
        <span class="w-[180px]">
          <OaSelect
            v-model="metric"
            size="md"
            :options="metricOptions"
            placeholder="指标"
          />
        </span>
        <span
          v-if="isAnalysis"
          class="w-[150px]"
        >
          <OaSelect
            v-model="compare"
            size="md"
            :options="OPERATING_COMPARE_OPTIONS"
            placeholder="对比"
          />
        </span>
      </div>
    </div>

    <!-- 趋势 + 排名/构成 -->
    <div class="grid grid-cols-1 gap-3 xl:grid-cols-2">
      <div
        class="card card-pad min-h-0"
        data-test="trend-chart"
      >
        <div class="mb-2 flex items-center justify-between text-[12px] font-bold text-ink-3">
          <span>趋势 · {{ metricLabel(metric) }}（按自然月）</span>
          <span class="font-normal">期间 {{ summary?.from || '—' }} ~ {{ summary?.to || '—' }}</span>
        </div>
        <div
          v-if="!trendPoints.length"
          class="text-[12.5px] text-ink-3"
        >
          当前期间/筛选/权限下无趋势数据
        </div>
        <div
          v-else
          class="flex h-[170px] items-end gap-3"
        >
          <div
            v-for="p in trendPoints"
            :key="p.month"
            class="flex min-w-0 flex-1 flex-col items-center justify-end gap-1"
            :data-test="`trend-point-${p.month}`"
          >
            <span class="text-[11px] tabular-nums text-ink-2">{{ moneyText(p.raw) }}</span>
            <div
              class="w-full max-w-[44px] rounded-t bg-accent"
              :style="{ height: trendHeight(p.value) }"
            />
            <span class="text-[11px] text-ink-3">{{ p.month }}</span>
          </div>
        </div>
      </div>

      <div
        class="card card-pad min-h-0"
        data-test="ranking-chart"
      >
        <div class="mb-2 flex items-center justify-between text-[12px] font-bold text-ink-3">
          <span>{{ tab === 'costComposition' ? '成本构成' : '排名' }} · {{ metricLabel(metric) }}</span>
          <span class="font-normal">Top 10</span>
        </div>
        <div
          v-if="!(isAnalysis ? analysisRanking.length : overviewRanking.length)"
          class="text-[12.5px] text-ink-3"
        >
          当前视图/权限下无排名数据
        </div>
        <template v-else-if="isAnalysis">
          <div
            v-for="r in analysisRanking"
            :key="`${r.dimKey}|${r.month}|${r.proj}|${r.abnormalCategory}`"
            class="mt-1.5 flex items-center gap-2 text-[12.5px]"
          >
            <span
              class="w-[130px] shrink-0 truncate text-ink-2"
              :title="r.dimLabel"
            >{{ r.rank }}. {{ r.dimLabel }}</span>
            <div class="h-2.5 min-w-0 flex-1 rounded bg-panel-2">
              <div
                class="h-2.5 rounded bg-accent"
                :style="{ width: `${Math.max(2, Math.round(Math.abs(amountNumber(analysisMetricValue(r, metric)) ?? 0) / rankingMax * 100))}%` }"
              />
            </div>
            <button
              type="button"
              class="w-[100px] shrink-0 text-right tabular-nums text-accent hover:underline"
              :data-test="`rank-amount-${r.dimKey || 'unknown'}`"
              @click="drillRankingAnalysis(r)"
            >
              {{ operatingMoney(analysisMetricValue(r, metric)) }}
            </button>
          </div>
        </template>
        <template v-else>
          <div
            v-for="r in overviewRanking"
            :key="r.proj"
            class="mt-1.5 flex items-center gap-2 text-[12.5px]"
          >
            <span
              class="w-[130px] shrink-0 truncate text-ink-2"
              :title="r.projectName"
            >{{ r.projectName || r.proj }}</span>
            <div class="h-2.5 min-w-0 flex-1 rounded bg-panel-2">
              <div
                class="h-2.5 rounded bg-accent"
                :style="{ width: `${Math.max(2, Math.round(Math.abs(amountNumber(overviewMetricValue(r, metric)) ?? 0) / rankingMax * 100))}%` }"
              />
            </div>
            <button
              type="button"
              class="w-[100px] shrink-0 text-right tabular-nums text-accent hover:underline"
              :data-test="`rank-amount-${r.proj}`"
              @click="drillRankingOverview(r)"
            >
              {{ operatingMoney(overviewMetricValue(r, metric)) }}
            </button>
          </div>
        </template>
      </div>
    </div>

    <!-- 明细表格 (OaTable 统一壳; 列排序/行展开/金额下钻) -->
    <OverviewTable
      v-if="!isAnalysis"
      v-model:col-filters="overviewColFilters"
      v-model:sort="overviewSort"
      @drill="drillOverview"
    />
    <AnalysisTable
      v-else
      v-model:col-filters="analysisColFilters"
      v-model:sort="analysisSort"
      :tab="tab"
      :metric="metric"
      :compare="compare"
      @drill="drillAnalysis"
    />

    <DrillDrawer
      :open="drill.open"
      :filters="filters"
      :period="drillPeriod"
      :metric="drill.metric"
      :metric-title="drill.metricTitle"
      :context="drill.context"
      @close="drill.open = false"
    />
  </div>
</template>
