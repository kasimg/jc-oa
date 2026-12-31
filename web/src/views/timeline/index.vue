<script setup lang="ts">
// 统一业务时间线 /timeline (ticket 02) — 只读查询页: 多维筛选 + 四类留痕详情抽屉 + 原单据跳转。
// 数据只吃 GET /api/bizTimeline (读键 bizTimeline; 服务端过权限/数据范围/供应商白名单并做字段脱敏),
// 列表行文案与脱敏结果以服务端下发为准; 前端只做展示映射 (biz/bizTimeline)。
// 筛选走服务端查询 (ListPane 查询/清空), 并发由 data 层 reqSeq 守卫; 露面真重拉 (useKeepAliveRefresh)。
import { computed, reactive, ref, shallowRef } from 'vue'
import { RouterLink, useRoute, type LocationQuery } from 'vue-router'
import { ArrowRight, RefreshCw, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import OaDateField from '@/components/OaDateField.vue'
import type { OaCol } from '@/components/OaTable.vue'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  timelineChangeViews, timelineDocLink, timelineDocText, timelineKindTone,
  timelineOccurredText, timelineProjectText, timelineSnapshotAmountViews, timelineValueText,
} from '@/biz/bizTimeline'
import {
  BIZ_TIMELINE_ROWS, EMPTY_TIMELINE_FILTERS, loadBizTimeline,
  type TimelineFilters, type TimelineRow,
} from '@/data/bizTimeline'
import { sizeText } from '@/utils/format'

const filters = reactive<TimelineFilters>({ ...EMPTY_TIMELINE_FILTERS })
const kw = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const detail = shallowRef<TimelineRow | null>(null)

async function reloadTimeline(): Promise<void> {
  await loadBizTimeline({ ...filters })
}

function applyFilter(): void {
  page.value = 1
  void reloadTimeline()
}

function resetFilter(): void {
  Object.assign(filters, EMPTY_TIMELINE_FILTERS)
  kw.value = ''
  clearColFilters()
  page.value = 1
  void reloadTimeline()
}

function clearDeepLinkFilter(which: 'project' | 'doc'): void {
  filters[which] = ''
  applyFilter()
}

// 异常中心等页跳转带入 ?project=&doc= 深链: 进页按路由查询初始化当前筛选
const route = useRoute()
function applyRouteQuery(q: LocationQuery): void {
  filters.project = typeof q.project === 'string' ? q.project : ''
  filters.doc = typeof q.doc === 'string' ? q.doc : ''
}
applyRouteQuery(route.query)
useSelfQueryWatch('timeline', () => route.query, (q) => {
  applyRouteQuery(q)
  page.value = 1
  void reloadTimeline()
})

// KeepAlive 露面真重拉 (含首挂): 按当前筛选重发 GET /api/bizTimeline
useKeepAliveRefresh(() => void reloadTimeline())

const columns: OaCol<TimelineRow>[] = [
  { key: 'operatedAt', title: '操作时间', width: 'w-[150px]', filterType: 'date', tdClass: 'whitespace-nowrap', text: (r) => r.operatedAt || '—', filterValue: (r) => r.operatedAt || '' },
  { key: 'occurredOn', title: '业务发生日', width: 'w-[105px]', filterType: 'date', tdClass: 'whitespace-nowrap', text: (r) => timelineOccurredText(r), filterValue: (r) => r.occurredOn || '' },
  { key: 'kind', title: '事件类型', width: 'w-[132px]', type: 'badge', filterType: 'enum', text: (r) => r.kindText || r.kind || '—', tone: (r) => timelineKindTone(r.kind) },
  { key: 'action', title: '动作', width: 'w-[78px]', filterType: 'enum', text: (r) => r.actionText || r.action || '—' },
  { key: 'docType', title: '单据类型', width: 'w-[110px]', filterType: 'enum', text: (r) => r.docTypeText || r.docType || '—' },
  { key: 'docCode', title: '单据编号', width: 'w-[140px]', strong: true, filterType: 'text', text: (r) => r.docCode || r.docId || '—', filterValue: (r) => r.docCode || r.docId || '' },
  { key: 'project', title: '项目', width: 'w-[180px]', filterType: 'enum', tdClass: 'max-w-[180px] truncate', text: (r) => timelineProjectText(r) || '—', tip: (r) => timelineProjectText(r), filterValue: (r) => timelineProjectText(r) || '' },
  { key: 'actor', title: '操作人', width: 'w-[95px]', filterType: 'enum', text: (r) => r.actorName || '—', filterValue: (r) => r.actorName || '' },
  { key: 'source', title: '来源', width: 'w-[68px]', filterType: 'enum', text: (r) => r.sourceText || r.source || '—' },
  { key: 'reason', title: '原因 / 说明', width: 'w-[180px]', filterType: 'text', tdClass: 'max-w-[180px] truncate', text: (r) => r.reason || '—', tip: (r) => r.reason, filterValue: (r) => r.reason || '' },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[64px]', acts: () => [{ k: 'view', t: '查看', icon: 'eye' }] },
]

const baseRows = computed(() => {
  const q = kw.value.trim().toLowerCase()
  if (!q) return [...BIZ_TIMELINE_ROWS]
  return BIZ_TIMELINE_ROWS.filter((r) =>
    [r.docCode, r.docId, timelineProjectText(r), r.actorName, r.reason, r.docTypeText, r.kindText]
      .some((s) => s.toLowerCase().includes(q)))
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => columns, {
  topFilterKey: () => [kw.value, filters.from, filters.to, filters.project, filters.doc, BIZ_TIMELINE_ROWS.length],
})

function openDetail(row: TimelineRow): void {
  detail.value = row
}

function onAct(row: TimelineRow, key: string): void {
  if (key === 'view') openDetail(row)
}

/** 详情抽屉数据 (随行快照; 打开期间筛选重拉不改抽屉内容) */
const detailSections = computed<KvSectionData[]>(() => {
  const r = detail.value
  if (!r) return []
  return [{
    title: '基本信息',
    items: [
      { k: '事件类型', v: r.kindText || r.kind || '—' },
      { k: '触发动作', v: r.actionText || r.action || '—' },
      { k: '原单类型', v: r.docTypeText || r.docType || '—' },
      { k: '原单编号', v: r.docCode || r.docId || '—' },
      { k: '单据版本', v: r.docVersion == null ? '—' : `v${r.docVersion}` },
      { k: '项目', v: timelineProjectText(r) || '—' },
      { k: '供应商', v: r.supplierName || r.supplierCode || '—' },
      { k: '业务发生日', v: timelineOccurredText(r) },
      { k: '操作时间', v: r.operatedAt || '—' },
      { k: '操作人', v: r.actorName || '—' },
      { k: '来源', v: r.sourceText || r.source || '—' },
      { k: '原因说明', v: r.reason || '—', wide: true },
    ],
  }]
})

const detailLink = computed(() => (detail.value ? timelineDocLink(detail.value) : null))
const detailDocText = computed(() => (detail.value ? timelineDocText(detail.value) : ''))
const detailOccurred = computed(() => (detail.value ? timelineOccurredText(detail.value) : ''))
const detailStatus = computed(() => detail.value?.status ?? null)
const detailSource = computed(() => detail.value?.sourceDoc ?? null)
const detailSnapshot = computed(() => detail.value?.snapshot ?? null)
const attachments = computed(() => detail.value?.sourceDoc?.attachments ?? [])
const changeViews = computed(() => (detail.value ? timelineChangeViews(detail.value.changes) : []))
const sourceBlocks = computed<{ key: string, title: string, text: string }[]>(() => {
  const s = detail.value?.sourceDoc
  if (!s) return []
  const out: { key: string, title: string, text: string }[] = []
  if (s.ocrRaw !== null) out.push({ key: 'ocr', title: 'OCR 识别原值', text: timelineValueText(s.ocrRaw) })
  if (s.confirmed !== null) out.push({ key: 'confirmed', title: '人工确认值', text: timelineValueText(s.confirmed) })
  if (s.diff !== null) out.push({ key: 'diff', title: '提交前差异', text: timelineValueText(s.diff) })
  return out
})

const snapshotSections = computed<KvSectionData[]>(() => {
  const s = detail.value?.snapshot
  if (!s) return []
  return [{
    title: '对账确认快照',
    items: [
      { k: '规则版本', v: s.ruleVersion || '—' },
      { k: '差额', v: s.diff || '—' },
      { k: '确认人', v: s.confirmedBy || '—' },
      { k: '确认时间', v: s.confirmedAt || '—' },
      { k: '结论', v: s.conclusion || '—', wide: true },
    ],
  }]
})
const snapshotDocViews = computed(() => (detail.value?.snapshot?.documents ?? []).map((d, i) => ({
  key: `${d.docType}-${d.docId || d.docCode}-${i}`,
  text: timelineDocText(d),
})))
const snapshotBlocks = computed<{ key: string, title: string, text: string }[]>(() => {
  const s = detail.value?.snapshot
  if (!s) return []
  const out: { key: string, title: string, text: string }[] = []
  if (s.relations !== null) out.push({ key: 'relations', title: '关联关系', text: timelineValueText(s.relations) })
  if (s.basis !== null) out.push({ key: 'basis', title: '计算依据', text: timelineValueText(s.basis) })
  return out
})
const snapshotAmountViews = computed(() => {
  const snap = detail.value?.snapshot
  return snap ? timelineSnapshotAmountViews(snap.amounts) : []
})

useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'timeline-refresh', label: '刷新', icon: RefreshCw, onClick: () => void reloadTimeline() },
]))

useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜索单据 / 项目 / 操作人 / 说明…',
  onUpdateSearch: (v) => { kw.value = v; page.value = 1 },
  cols: columns,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: resetFilter,
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="业务时间线" />

    <DataLoadBanner
      tag="bizTimeline"
      :retry="() => void reloadTimeline()"
    />

    <div class="mb-2 flex flex-none flex-wrap items-center gap-2">
      <OaDateField
        v-model="filters.from"
        class="inp h-9 w-[140px]"
      />
      <span class="text-ink-3">~</span>
      <OaDateField
        v-model="filters.to"
        class="inp h-9 w-[140px]"
      />
      <button
        type="button"
        class="btn h-9"
        @click="applyFilter"
      >
        查询
      </button>
      <span
        v-if="filters.project"
        class="inline-flex items-center gap-1 rounded-[8px] border border-accent/25 bg-accent-soft px-2 py-1 text-[12px] font-medium text-accent"
      >
        项目：{{ filters.project }}
        <button
          type="button"
          aria-label="清除项目范围"
          @click="clearDeepLinkFilter('project')"
        >
          <X class="h-3 w-3" />
        </button>
      </span>
      <span
        v-if="filters.doc"
        class="inline-flex items-center gap-1 rounded-[8px] border border-accent/25 bg-accent-soft px-2 py-1 text-[12px] font-medium text-accent"
      >
        单据：{{ filters.doc }}
        <button
          type="button"
          aria-label="清除单据范围"
          @click="clearDeepLinkFilter('doc')"
        >
          <X class="h-3 w-3" />
        </button>
      </span>
    </div>

    <ListPane
      v-model:search="kw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索单据 / 项目 / 操作人 / 说明…"
      :has-extra-active="Boolean(filters.from || filters.to || filters.project || filters.doc)"
      :cols="columns"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: TimelineRow) => r.id"
      :row-click="openDetail"
      min-width="min-w-[1340px]"
      empty-text="暂无业务留痕记录"
      @reset="resetFilter"
      @act="onAct"
    />

    <Drawer
      v-if="detail"
      :open="true"
      :title="detail.kindText || detail.kind || '业务留痕详情'"
      size="md"
      module="finance"
      @close="detail = null"
    >
      <template #subtitle>
        {{ detailDocText }} · {{ detailOccurred }} · {{ detail.operatedAt || '—' }}
      </template>

      <div class="space-y-4">
        <KvGrid :sections="detailSections" />

        <div
          v-if="detailLink"
          class="flex items-center justify-between gap-3 rounded-[10px] bg-panel-2 px-4 py-3"
        >
          <span class="min-w-0 truncate text-[13px] text-ink">原单据：{{ detailDocText }}</span>
          <RouterLink
            :to="detailLink"
            class="btn shrink-0"
          >
            查看原单据
          </RouterLink>
        </div>

        <div
          v-if="detailStatus"
          class="rounded-[10px] border border-line px-4 py-3"
        >
          <div class="mb-1.5 text-[12px] font-bold text-ink-3">
            状态流转
          </div>
          <div class="flex flex-wrap items-center gap-2 text-[13px] text-ink">
            <span class="badge mute">{{ detailStatus.fromStatus || '—' }}</span>
            <ArrowRight class="h-3.5 w-3.5 text-ink-3" />
            <span class="badge teal">{{ detailStatus.toStatus || '—' }}</span>
          </div>
        </div>

        <div
          v-if="changeViews.length"
          class="overflow-hidden rounded-[10px] border border-line"
        >
          <div class="border-b border-line px-4 py-2.5 text-[12px] font-bold text-ink-3">
            字段变更（{{ changeViews.length }}）
          </div>
          <div class="divide-y divide-line">
            <div
              v-for="c in changeViews"
              :key="c.key"
              class="px-4 py-3"
            >
              <div class="flex flex-wrap items-center gap-2">
                <span class="text-[13px] font-semibold text-ink">{{ c.label }}</span>
                <span
                  v-if="c.field"
                  class="font-mono text-[11.5px] text-ink-3"
                >{{ c.field }}</span>
                <span
                  v-if="c.masked"
                  class="badge warn"
                >已脱敏</span>
                <span
                  v-else-if="c.sensitivity"
                  class="badge mute"
                >{{ c.sensitivity }}</span>
              </div>
              <div class="mt-1.5 text-[13px] leading-[1.7] text-ink-2">
                <span class="text-ink-3">修改前</span> {{ c.before }}
                <ArrowRight class="mx-1.5 inline h-3.5 w-3.5 align-[-2px] text-ink-3" />
                <span class="text-ink-3">修改后</span> {{ c.after }}
              </div>
            </div>
          </div>
        </div>

        <div
          v-if="detailSource"
          class="space-y-3"
        >
          <div class="text-[12px] font-bold text-ink-3">
            原始凭证及识别结果
          </div>
          <div class="space-y-3 rounded-[10px] border border-line p-4">
            <div v-if="attachments.length">
              <div class="mb-1.5 text-[12.5px] font-semibold text-ink-2">
                附件（{{ attachments.length }}）
              </div>
              <div class="space-y-1.5">
                <div
                  v-for="a in attachments"
                  :key="a.id || a.name"
                  class="flex items-center justify-between gap-2 text-[13px] text-ink"
                >
                  <span class="truncate">{{ a.name || '未命名附件' }}</span>
                  <span class="shrink-0 text-[12px] text-ink-3">
                    {{ a.type || '—' }}<template v-if="a.size !== null"> · {{ sizeText(a.size) }}</template>
                  </span>
                </div>
              </div>
            </div>
            <div
              v-else
              class="text-[12.5px] text-ink-3"
            >
              无附件
            </div>
            <div
              v-for="b in sourceBlocks"
              :key="b.key"
              class="space-y-1"
            >
              <div class="text-[12.5px] font-semibold text-ink-2">
                {{ b.title }}
              </div>
              <pre class="whitespace-pre-wrap break-all rounded-[8px] bg-panel-2 p-3 text-[12px] leading-[1.6] text-ink-2">{{ b.text }}</pre>
            </div>
          </div>
        </div>

        <div
          v-if="detailSnapshot"
          class="space-y-3"
        >
          <KvGrid :sections="snapshotSections" />
          <div class="space-y-3 rounded-[10px] border border-line p-4">
            <div v-if="snapshotDocViews.length">
              <div class="mb-1.5 text-[12.5px] font-semibold text-ink-2">
                关联单据（{{ snapshotDocViews.length }}）
              </div>
              <div class="space-y-1.5">
                <div
                  v-for="d in snapshotDocViews"
                  :key="d.key"
                  class="text-[13px] text-ink"
                >
                  {{ d.text }}
                </div>
              </div>
            </div>
            <div v-if="snapshotAmountViews.length">
              <div class="mb-1.5 text-[12.5px] font-semibold text-ink-2">
                快照金额项（{{ snapshotAmountViews.length }}）
              </div>
              <div class="divide-y divide-line rounded-[8px] border border-line">
                <div
                  v-for="a in snapshotAmountViews"
                  :key="a.key"
                  class="flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-[13px]"
                >
                  <span class="text-ink">
                    {{ a.label }}
                    <span
                      v-if="a.masked"
                      class="badge warn ml-1"
                    >已脱敏</span>
                  </span>
                  <span class="text-ink-2">{{ a.value }}</span>
                </div>
              </div>
            </div>
            <div
              v-for="b in snapshotBlocks"
              :key="b.key"
              class="space-y-1"
            >
              <div class="text-[12.5px] font-semibold text-ink-2">
                {{ b.title }}
              </div>
              <pre class="whitespace-pre-wrap break-all rounded-[8px] bg-panel-2 p-3 text-[12px] leading-[1.6] text-ink-2">{{ b.text }}</pre>
            </div>
          </div>
        </div>
      </div>
    </Drawer>
  </div>
</template>
