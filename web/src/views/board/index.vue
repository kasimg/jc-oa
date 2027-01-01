<script setup lang="ts">
// 项目进度看板 (/board) — 业务筛选「改完点刷新才重算」；F10 三组 checkbox 面板+完成率口径；F11 图卡区重建；F12 下钻三件套；F132 呈现细节（口径行计数/独立空态/chart-hit 整体可点/KPI icon·tone/无日报文案）
// 样式统一 刀3: 维度控件裸排(不进卡) + KpiStrip 统计行 + 图表卡 ChartCard×PaneRow 编排; 页内 15px 标题行删除, 标题/说明归卡头
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Folder, IdCard, Info, RotateCw, Target } from 'lucide-vue-next'
import BarList from '@/components/BarList.vue'
import ChartCard from '@/components/ChartCard.vue'
import ColChart from '@/components/ColChart.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/oaTableTypes'
import type { ColumnFilterMap, FacetLoader } from '@/biz/tableFilter'
import DonutChart from '@/components/DonutChart.vue'
import BoardDrillModal from '@/components/BoardDrillModal.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import PaneRow from '@/components/PaneRow.vue'
import BoardProjTable from './BoardProjTable.vue'
import DualBarList from '@/components/DualBarList.vue'
import DualAxisColChart from '@/components/DualAxisColChart.vue'
import LineChart from '@/components/LineChart.vue'
import { PROJECTS } from '@/data/projects'
import {
  boardCustDoneRows, boardDrillRows, boardInvariant, boardPmDualRows, boardPmHeadsRows, boardProjTableRows, boardStats,
  boardStatusRows, boardTime, custNote, custOptions, emptySel, pmNote, pmOptions, sortPmDual, type BoardSel,
  type FilterGroup,
} from '@/data/boards'
import { boardLSRead, boardLSWrite, bucketWord, segs, spanValid } from '@/biz/board'
import { toast } from '@/stores/toast'
const router = useRouter()

/** 整行进项目详情 (名称链接退役) */
function goProject(id: string): void {
  void router.push(`/project/${id}`)
}
import { moneyMax as money } from '@/utils/format'

const SEGS = segs()
const firstSeg = SEGS[0]
if (!firstSeg) throw new Error('看板分段种子为空')
const DEF = { from: firstSeg.from, to: firstSeg.to }

const GROUPS: FilterGroup[] = [
  { key: 'proj', label: '项目', searchPh: '搜索项目', options: PROJECTS.map((p) => p.name) },
  { key: 'cust', label: '客户', searchPh: '搜索客户', options: custOptions(), note: custNote },
  { key: 'pm', label: '项目经理', searchPh: '搜索项目经理', options: pmOptions(), note: pmNote },
]

// F131 看板状态记在本地，切页回来口径不变（SRC Board.vue:56-62,136-137,202）：草稿从 localStorage 起，
// 点「刷新」才落库；分段/PM 排序即点即存。与 /boardfin 共用同一组键，两页口径互通。
function pickArr(k: 'proj' | 'cust' | 'pm'): string[] {
  const v = boardLSRead<unknown>(k, null)
  return Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string') : []
}
const savedSpan = boardLSRead<Partial<{ from: string, to: string }> | null>('span', null)
const draftFrom = ref(savedSpan?.from || DEF.from)
const draftTo = ref(savedSpan?.to || DEF.to)
const draft = ref<BoardSel>({ proj: pickArr('proj'), cust: pickArr('cust'), pm: pickArr('pm') })
const applied = ref({ from: draftFrom.value, to: draftTo.value, proj: [...draft.value.proj], cust: [...draft.value.cust], pm: [...draft.value.pm] })

function refresh(): void {
  if (!draftFrom.value || !draftTo.value) {
    toast('起止日期都要选', 'err')
    return
  }
  if (!spanValid({ from: draftFrom.value, to: draftTo.value })) {
    toast('结束日期不能早于开始日期', 'err')
    return
  }
  applied.value = { from: draftFrom.value, to: draftTo.value, proj: [...draft.value.proj], cust: [...draft.value.cust], pm: [...draft.value.pm] }
  boardLSWrite('span', { from: draftFrom.value, to: draftTo.value })
  boardLSWrite('proj', draft.value.proj)
  boardLSWrite('cust', draft.value.cust)
  boardLSWrite('pm', draft.value.pm)
}
function reset(): void {
  draftFrom.value = DEF.from
  draftTo.value = DEF.to
  draft.value = emptySel()
  refresh()
}

// 筛选迁入左侧 FilterRail（工单 07）：变更即实时生效重算 KPI 与图表
// eslint-disable-next-line @typescript-eslint/no-explicit-any
const RAIL_COLS: OaCol<any>[] = GROUPS.map((g) => ({
  key: g.key,
  title: g.label,
  filterable: true,
  filterType: 'enum',
}))

const railColFilters = computed<ColumnFilterMap>(() => {
  const out: ColumnFilterMap = {}
  for (const g of GROUPS) {
    const vals = draft.value[g.key]
    if (vals.length) out[g.key] = { values: [...vals] }
  }
  return out
})

const railFacetLoader: FacetLoader = async (colKey, kw) => {
  const g = GROUPS.find((x) => x.key === colKey)
  if (!g) return { items: [], truncated: false, totalDistinct: 0 }
  const q = kw.trim().toLowerCase()
  const matched = q ? g.options.filter((o) => o.toLowerCase().includes(q)) : g.options
  return {
    items: matched.map((o) => ({
      value: o,
      label: g.note ? `${o} · ${g.note(o)}` : o,
      count: 1,
    })),
    truncated: false,
    totalDistinct: g.options.length,
  }
}

function onRailColFilters(next: ColumnFilterMap): void {
  draft.value = {
    proj: next.proj?.values ? [...next.proj.values] : [],
    cust: next.cust?.values ? [...next.cust.values] : [],
    pm: next.pm?.values ? [...next.pm.values] : [],
  }
  refresh()
}

function onRailSpanStart(v: string): void {
  draftFrom.value = v
  if (draftFrom.value && draftTo.value && spanValid({ from: draftFrom.value, to: draftTo.value })) {
    refresh()
  }
}

function onRailSpanEnd(v: string): void {
  draftTo.value = v
  if (draftFrom.value && draftTo.value && spanValid({ from: draftFrom.value, to: draftTo.value })) {
    refresh()
  }
}

const stats = computed(() => boardStats(applied.value.from, applied.value.to, applied.value))

// 取消完成率: 显示客户预估量与分单位执行完成量 (不混加不同单位)
const statStrip = computed<KpiStripItem[]>(() => [
  { label: '项目总量', value: `${stats.value.projCount}` },
  { label: '客户预估量', value: money(stats.value.est) },
  { label: '执行完成量（分单位）', value: stats.value.doneByUnit.length ? stats.value.doneByUnit.map((u) => `${u.label} ${money(u.value)}`).join(' · ') : '—' },
  { label: '总投入人力', value: money(stats.value.heads) },
])

// F11 图卡区：状态 donut / 客户完成量 / PM 投入人力 / PM 完成量·完成率（排序 toggle）/ 项目表格+双轴图
const statusRows = computed(() => boardStatusRows(applied.value.from, applied.value.to, applied.value))
const custDoneRows = computed(() => boardCustDoneRows(applied.value.from, applied.value.to, applied.value))
const pmHeadsRows = computed(() => boardPmHeadsRows(applied.value.from, applied.value.to, applied.value))
const pmDualRows = computed(() => boardPmDualRows(applied.value.from, applied.value.to, applied.value))
// PM 双轴排序记在本地（SRC pmsort）
const savedSort = boardLSRead<Partial<{ by: string, dir: string }> | null>('pmsort', null)
const sortDir = ref<'desc' | 'asc'>(savedSort?.dir === 'asc' ? 'asc' : 'desc')
function setDir(dir: 'desc' | 'asc'): void {
  sortDir.value = dir
  boardLSWrite('pmsort', { dir: sortDir.value })
}
const pmDualSorted = computed(() => sortPmDual(pmDualRows.value, sortDir.value))
// PM 完成量分单位出条 (不混加不同单位); key = 项目经理, 点击仍按 PM 下钻
const pmBars = computed(() => pmDualSorted.value.flatMap((r) => r.units.map((u) => ({
  label: `${r.label} · ${u.unit}`, value: u.done, rate: '' as const, key: r.label,
}))))
const projRows = computed(() => boardProjTableRows(applied.value.from, applied.value.to, applied.value))

// 各项目表 (刀3批5 迁 OaTable, 2026-11-18 样式漏网清剿刀A 抽子件 BoardProjTable 归位看板签:
// 表格卡与 KpiStrip 不再同文件共现); PM 双轴图的按完成量/完成率·升降序是图卡自带 toggle
// (boardLSWrite 持久化), 不走表头模型原样保留

// 时间维度：只跟分段按钮联动，不带业务筛选；分段选择记在本地（SRC range）
const savedSeg = boardLSRead<string | null>('range', null)
const segKey = ref(SEGS.find((s) => s.key === savedSeg)?.key ?? firstSeg.key)
function setSeg(k: string): void {
  segKey.value = k
  boardLSWrite('range', k)
}
const seg = computed(() => SEGS.find((s) => s.key === segKey.value) ?? firstSeg)
const time = computed(() => boardTime(seg.value.from, seg.value.to))
const unitWord = computed(() => bucketWord(seg.value.from, seg.value.to))

const inv = computed(() => boardInvariant())

// F132 时间维度与不变区 KPI 补 icon/tone（SRC Board.vue:435-441,483-490 KpiCard）：图标只做色彩分组不承担信息
const KPI_ICONS = { folder: Folder, target: Target, id: IdCard } as const
type KpiIcon = keyof typeof KPI_ICONS
const KPI_TONE: Record<string, string> = {
  '': 'bg-accent-soft text-accent',
  info: 'bg-info-soft text-info',
  warn: 'bg-warn-soft text-warn',
  clay: 'bg-accent-soft-2 text-accent-2',
}
/** KPI_TONE 色档 (底色+字色一段) → KpiStrip 图标章的两个 prop (取色仍单源 data 侧, 组件不认色档) */
function iconParts(tone: string): { iconSoft: string, iconText: string } {
  const [soft = 'bg-info-soft', text = 'text-accent'] = (KPI_TONE[tone] ?? '').split(' ')
  return { iconSoft: soft, iconText: text }
}
type KpiCardDef = { label: string, value: string, sub: string, icon: KpiIcon, tone: string }
/** KPI 三格形状 → KpiStrip items (icon/tone 变体集一处折算) */
function toStrip(cards: KpiCardDef[]): KpiStripItem[] {
  return cards.map((c) => ({
    label: c.label,
    value: c.value,
    ...(c.sub ? { subs: [c.sub] } : {}),
    icon: KPI_ICONS[c.icon],
    ...iconParts(c.tone),
  }))
}

// 无日报时 foot 打「区间内没有日报」（SRC :121 timeKpi.rate 同款），不再显示「合格率 —」
const timeStrip = computed<KpiStripItem[]>(() => toStrip([
  { label: '新增项目量', value: `${time.value.newProj}`, sub: '', icon: 'folder', tone: '' },
  { label: '完成量 / 合格率', value: money(time.value.done), sub: time.value.quality === '' ? '区间内没有日报' : `合格率 ${time.value.quality}%`, icon: 'target', tone: 'warn' },
  { label: '投入人力', value: money(time.value.heads), sub: '', icon: 'id', tone: 'clay' },
]))
// 无日报时 foot 打「合格率暂无日报数据」（SRC :487 fixed.rate 同款）
const invStrip = computed<KpiStripItem[]>(() => toStrip([
  { label: '历史项目总量', value: `${inv.value.proj}`, sub: '', icon: 'folder', tone: '' },
  { label: '历史完成量 / 合格率', value: money(inv.value.done), sub: inv.value.quality === '' ? '合格率暂无日报数据' : `合格率 ${inv.value.quality}%`, icon: 'target', tone: 'warn' },
  { label: '历史投入人力', value: money(inv.value.heads), sub: '', icon: 'id', tone: 'clay' },
]))

// F12 下钻三件套：卡头「查看项目列表」/客户行点击 → 全量弹窗（原站客户行不按客户过滤，照抄）；
// PM 双轴行点击 → 按 PM 过滤（标题「项目经理：X」，副题尾段 = PM 名）
const drill = ref<{ title: string, subTail: string, pm: string } | null>(null)
const drillRows = computed(() =>
  drill.value ? boardDrillRows(applied.value.from, applied.value.to, applied.value, drill.value.pm) : [],
)
function openDrill(): void {
  drill.value = { title: '项目列表', subTail: '点行进项目详情', pm: '' }
}
function openDrillPm(pm: string): void {
  drill.value = { title: `项目经理：${pm}`, subTail: pm, pm }
}

useFilterRail(computed<FilterRailConfig>(() => ({
  sharedLabel: '筛选条件',
  sharedFilters: [
    {
      key: 'span',
      label: '统计区间',
      kind: 'range',
      value: draftFrom.value,
      valueEnd: draftTo.value,
      placeholderStart: '开始日期',
      placeholderEnd: '结束日期',
      onUpdate: onRailSpanStart,
      onUpdateEnd: onRailSpanEnd,
    },
    {
      key: 'seg',
      label: '时间分段',
      kind: 'select',
      value: segKey.value,
      options: SEGS.map((s) => ({ value: s.key, label: s.label })),
      onUpdate: setSeg,
    },
  ],
  cols: RAIL_COLS,
  colFilters: railColFilters.value,
  facetLoader: railFacetLoader,
  onUpdateColFilters: onRailColFilters,
  onClearAll: reset,
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'board-refresh', label: '刷新', icon: RotateCw, primary: true, onClick: refresh },
]))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (刀2b: TabCenter 对 projects 退役); 进度/收支互跳由 CenterTabs 承担 -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="项目管理"
    >
      <button
        class="btn primary"
        @click="refresh"
      >
        <RotateCw class="h-4 w-4" />
        刷新
      </button>
    </PageHeader>

    <!-- 筛选已迁入左侧 FilterRail（工单 07），内容区仅保留当前口径只读提示 -->
    <div class="flex items-center gap-1.5 text-[12.5px] text-ink-2">
      <Info class="h-3.5 w-3.5 shrink-0" />
      <span>当前口径： {{ applied.from }} ~ {{ applied.to }}<template
        v-if="applied.proj.length"
      > · 项目 {{ applied.proj.length }} 个</template><template
        v-if="applied.cust.length"
      > · 客户 {{ applied.cust.length }} 个</template><template
        v-if="applied.pm.length"
      > · 项目经理 {{ applied.pm.length }} 人</template></span>
    </div>

    <!-- 数字区: 业务维度三格 (KpiStrip 独占一行等分) -->
    <KpiStrip :items="statStrip" />

    <!-- 图卡区 行1: 主 各客户完成量 / 次 各状态项目量 -->
    <PaneRow template="split">
      <ChartCard
        title="各客户完成量"
      >
        <template #extra>
          <button
            type="button"
            class="text-[13px] text-accent hover:underline"
            @click="openDrill"
          >
            查看项目列表
          </button>
        </template>
        <div
          class="cursor-pointer rounded-[12px] p-1 transition-colors hover:bg-panel-2 focus-visible:outline-2 focus-visible:outline-accent focus-visible:outline-offset-2"
          role="button"
          tabindex="0"
          @click="openDrill"
          @keydown.enter.prevent="openDrill"
        >
          <BarList
            :rows="custDoneRows"
            empty="暂无数据"
          />
        </div>
      </ChartCard>
      <ChartCard
        title="各状态项目量"
      >
        <template #extra>
          <button
            type="button"
            class="text-[13px] text-accent hover:underline"
            @click="openDrill"
          >
            查看项目列表
          </button>
        </template>
        <div
          class="cursor-pointer rounded-[12px] p-1 transition-colors hover:bg-panel-2 focus-visible:outline-2 focus-visible:outline-accent focus-visible:outline-offset-2"
          role="button"
          tabindex="0"
          @click="openDrill"
          @keydown.enter.prevent="openDrill"
        >
          <DonutChart
            :rows="statusRows"
            empty="暂无数据"
          />
        </div>
      </ChartCard>
    </PaneRow>

    <!-- 行2: PM 完成量 / 完成率 双轴 (排序 toggle 归卡头 extra) + PM 投入人力 -->
    <PaneRow template="split">
      <ChartCard
        title="各项目经理完成量"
      >
        <template #extra>
          <div class="flex items-center gap-1 rounded-[8px] bg-panel-2 p-[3px]">
            <button
              v-for="d in ['desc', 'asc'] as const"
              :key="d"
              class="rounded-[6px] px-3 py-1 text-[12.5px] transition-colors"
              :class="sortDir === d ? 'bg-bg font-semibold text-ink shadow-card' : 'text-ink-3 hover:text-ink'"
              @click="setDir(d)"
            >
              {{ d === 'desc' ? '降序' : '升序' }}
            </button>
          </div>
        </template>
        <DualBarList
          class="mt-2"
          rate-label=""
          clickable
          empty="当前筛选下没有项目"
          :rows="pmBars"
          @row-click="openDrillPm"
        />
      </ChartCard>
      <ChartCard
        title="各项目经理投入人力"
      >
        <template #extra>
          <button
            type="button"
            class="shrink-0 text-[13px] text-accent hover:underline"
            @click="openDrill"
          >
            查看项目列表
          </button>
        </template>
        <div
          class="cursor-pointer rounded-[12px] p-1 transition-colors hover:bg-panel-2 focus-visible:outline-2 focus-visible:outline-accent focus-visible:outline-offset-2"
          role="button"
          tabindex="0"
          @click="openDrill"
          @keydown.enter.prevent="openDrill"
        >
          <ColChart
            :rows="pmHeadsRows"
            empty="暂无人力填报"
          />
        </div>
      </ChartCard>
    </PaneRow>

    <!-- 行3: 各项目表格 (子件 BoardProjTable) + 双轴条形图 (一卡一职: 表格卡与图表卡分列) -->
    <PaneRow template="split">
      <BoardProjTable
        :rows="projRows"
        @pick="goProject"
      />
      <ChartCard
        title="各项目完成量 / 合格率"
      >
        <DualBarList
          class="mt-1"
          rate-label="合格率（同图次轴 0~100%）"
          empty="当前筛选下没有项目"
          :rows="projRows.flatMap((r) => r.doneUnits.map((u) => ({ label: `${r.name} · ${u.unit}`, value: u.done, rate: r.quality })))"
        />
      </ChartCard>
    </PaneRow>

    <KpiStrip :items="timeStrip" />
    <PaneRow template="full">
      <ChartCard
        :title="`${unitWord}：完成量 + 合格率`"
      >
        <DualAxisColChart
          empty="区间内没有日报数据"
          :done="time.doneRows"
          :rate="time.qualityRows"
        />
      </ChartCard>
    </PaneRow>
    <PaneRow template="half">
      <ChartCard :title="`${unitWord}：投入人力`">
        <ColChart
          :rows="time.headsRows"
          empty="区间内没有人力填报"
        />
      </ChartCard>
      <ChartCard :title="`${unitWord}：各状态项目量`">
        <DonutChart
          :rows="time.statusRows"
          empty="区间内没有项目"
        />
      </ChartCard>
    </PaneRow>
    <PaneRow template="full">
      <ChartCard :title="`${unitWord}：新增项目量`">
        <LineChart
          :rows="time.newProjRows"
          empty="区间内没有新增项目"
        />
      </ChartCard>
    </PaneRow>

    <!-- 不变区: 历史总量 (口径固定, 不随筛选与时间窗) -->
    <KpiStrip :items="invStrip" />

    <!-- F12 下钻弹窗：项目列表（全量/PM 过滤）+ 二级供应商明细 -->
    <BoardDrillModal
      :open="!!drill"
      :title="drill?.title ?? ''"
      :sub-tail="drill?.subTail ?? ''"
      :from="applied.from"
      :to="applied.to"
      :rows="drillRows"
      @close="drill = null"
    />
  </div>
</template>
