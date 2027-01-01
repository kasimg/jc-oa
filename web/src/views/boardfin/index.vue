<script setup lang="ts">
// 项目收支看板 (/boardfin) — 纯只读；F13：筛选区换三组 checkbox 面板（刷新才查）+ 收入口径改「AR 挂项目应收合计」
// + 业务维度图卡区 5 块重建；F14：时间维度组合图（收入/支出/当期利润）+ 现金流「支出归集」卡与在途支出警示条
// 样式统一 刀3: 维度控件裸排(不进卡) + KpiStrip 统计行 + 图表卡 ChartCard×PaneRow 编排; 页内 15px 标题行删除, 标题/说明归卡头
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { FileText, Info, RotateCw, Send, TriangleAlert, TrendingUp } from 'lucide-vue-next'
import BarList from '@/components/BarList.vue'
import ChartCard from '@/components/ChartCard.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/oaTableTypes'
import type { ColumnFilterMap, FacetLoader } from '@/biz/tableFilter'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import BidirBarList from '@/components/BidirBarList.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import PaneRow from '@/components/PaneRow.vue'
import FinComboChart from '@/components/FinComboChart.vue'
import ProfitSummaryTable from './ProfitSummaryTable.vue'
import { PROJECTS } from '@/data/projects'
import { FIN_BASES, type Basis } from '@/data/finboard'
import {
  boardProjects, custNote, custOptions, emptySel, expenseByProject, finCostRows, finCustIncomeRows, finInvariant,
  finPmProfitRows, finProfitTableRows, finProjExpenseRows, finStats, finTime, paidExpenseRows, pendingOut, pmNote,
  pmOptions, type BoardSel, type FilterGroup,
} from '@/data/boards'
import { projName } from '@/data/settles'
import { ensureFinCashBoot, resetFinCashBoot } from '@/data/finCash'
import { ensureSettleUnifiedBoot } from '@/data/settleUnified'
import { bootErrorText } from '@/data/helpers'
import { bucketWord, boardLSRead, boardLSWrite, segs, spanValid } from '@/biz/board'
import { toast } from '@/stores/toast'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
const router = useRouter()

/** 整行进项目详情 (名称链接退役) */
function goProject(id: string): void {
  void router.push(`/project/${id}`)
}
import { money as money2 } from '@/utils/format'

// 现金流两腿换水兜一次 (模块 import 已自动跑, 这里按视图触发惯例再兜; D4-②)
// 收支口径改吃项目月度对账台账 (GET /api/reconcileLedger 单源; 服务端已按角色裁行/脱敏)
function reloadUnified(): void {
  void ensureSettleUnifiedBoot().catch((e: unknown) => { toast(bootErrorText(e), 'err') })
}
function reloadCash(): void {
  resetFinCashBoot()
  void ensureFinCashBoot()
}
onMounted(() => {
  void ensureFinCashBoot()
  reloadUnified()
})
// KeepAlive 露面重拉 (红线 §1.3): 对账台账与现金台账切回应同步刷新; 首激活与 onMounted 同飞不双发
let firstActivation = true
useKeepAliveRefresh(() => {
  if (firstActivation) {
    firstActivation = false
    return
  }
  reloadCash()
  reloadUnified()
})

const SEGS = segs()
const seg0 = SEGS[0]
if (!seg0) throw new Error('分段种子为空：segs() 至少要返回一段时间分段')
const DEF = { from: seg0.from, to: seg0.to }

const groups = computed<FilterGroup[]>(() => [
  { key: 'proj', label: '项目', searchPh: '搜索项目', options: PROJECTS.map((p) => p.name) },
  { key: 'cust', label: '客户', searchPh: '搜索客户', options: custOptions(), note: custNote },
  { key: 'pm', label: '项目经理', searchPh: '搜索项目经理', options: pmOptions(), note: pmNote },
])

// F131 看板状态记在本地，切页回来口径不变（SRC BoardFin.vue:65-71,147-155）：与 /board 共用同一组键
// （span/proj/cust/pm 两页互通），本页另有 口径 fmode 与分段 range。草稿从 localStorage 起，点「刷新」才落库。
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
  if (!spanValid({ from: draftFrom.value, to: draftTo.value })) {
    toast('时间区间不合法', 'err')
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
const RAIL_COLS = computed<OaCol<any>[]>(() => groups.value.map((g) => ({
  key: g.key,
  title: g.label,
  filterable: true,
  filterType: 'enum',
})))

const railColFilters = computed<ColumnFilterMap>(() => {
  const out: ColumnFilterMap = {}
  for (const g of groups.value) {
    const vals = draft.value[g.key]
    if (vals.length) out[g.key] = { values: [...vals] }
  }
  return out
})

const railFacetLoader: FacetLoader = async (colKey, kw) => {
  const g = groups.value.find((x) => x.key === colKey)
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

// 双口径边界旁注 (ADR 0003): 权责发生制区不含项目报销 / 实付/成本明细区含项目报销
const BOUNDARY = { accrual: '权责发生制区（不含项目报销）', paid: '实付/成本明细区（含项目报销）' } as const

const fin = computed(() => finStats(applied.value.from, applied.value.to, applied.value))
// 未结算/受限的项目应收保留占位语义, 不折叠成 0.00
function placeholder(v: number | null, entered: boolean): string {
  return v === null ? (entered ? '—' : '未结算') : money2(v)
}
// F134：毛利率零收入打 0%，不写「—」—— 那是把「没有收入」说成「利润率未知」（SRC BoardFin.vue:276 同式）
const marginRate = computed(() => fin.value.income === null ? '—'
  : `${fin.value.income > 0 && fin.value.profit !== null ? Math.round((fin.value.profit / fin.value.income) * 100) : 0}%`)
const scopeCount = computed(() => boardProjects(applied.value.from, applied.value.to, applied.value).length)

// 业务维度: 项目应收/供应商应付/待结算金额/其他应付/项目应付/双侧结算差额/项目结余 (统一口径)
const finStrip = computed<KpiStripItem[]>(() => [
  { label: '项目应收', value: placeholder(fin.value.income, fin.value.incomeEntered), icon: FileText, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '供应商应付', value: money2(fin.value.supplierPayable), icon: Send, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '待结算金额', value: money2(fin.value.pendingTotal), icon: Info, iconSoft: 'bg-info-soft', iconText: 'text-info' },
  { label: '其他应付', value: money2(fin.value.otherPayable), icon: Info, iconSoft: 'bg-info-soft', iconText: 'text-info' },
  { label: '项目应付', value: money2(fin.value.payable), icon: Send, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '内部基地成本', value: money2(fin.value.internalBaseCost), icon: Info, iconSoft: 'bg-info-soft', iconText: 'text-info' },
  { label: '双侧结算差额', value: placeholder(fin.value.dualDiff, fin.value.incomeEntered), icon: TrendingUp, iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
  { label: '项目结余', value: placeholder(fin.value.balance, fin.value.incomeEntered), subs: [`结余率 ${marginRate.value}`], tone: (fin.value.balance ?? 0) < 0 ? 'down' : '', icon: TrendingUp, iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
])

// F13 图卡区 5 块
const custIncRows = computed(() => finCustIncomeRows(applied.value.from, applied.value.to, applied.value))
const projExpRows = computed(() => finProjExpenseRows(applied.value.from, applied.value.to, applied.value))
const pmProfitRows = computed(() => finPmProfitRows(applied.value.from, applied.value.to, applied.value))
// F134 行2 实付归集卡：逐项目柱 + 末行「非项目支出」（SRC BoardFin.vue:196-207 paidRows 同式）——
// 「按项目：支出」是权责（执行价 × 完成量），这张是实付（流水核销结果），并排放不替换
const payRows = computed(() => {
  const payAgg = expenseByProject(paidExpenseRows(), applied.value.from, applied.value.to)
  const ids = new Set(boardProjects(applied.value.from, applied.value.to, applied.value).map((p) => p.id))
  const rows = Object.entries(payAgg.byProj)
    .filter(([pid]) => ids.has(pid))
    .map(([pid, v]) => ({ label: projName(pid).slice(0, 12), value: v }))
    .sort((a, b) => b.value - a.value)
  const inScope = rows.reduce((s, r) => s + r.value, 0)
  if (payAgg.none) rows.push({ label: '非项目支出', value: payAgg.none })
  return { rows, inScope, none: payAgg.none }
})
const profitRows = computed(() => finProfitTableRows(applied.value.from, applied.value.to, applied.value))

// 刀3批4 迁 OaTable; 2026-11-18 样式漏网清剿刀A 抽子件 ProfitSummaryTable 归位看板签
// (表格卡与 KpiStrip 不再同文件共现); 项目名不做链接, 整行点击跳详情

// 时间维度：口径 toggle + 分段，都只联动本区；两选择都记在本地（SRC fmode / range）
const savedMode = boardLSRead<string | null>('fmode', null)
const basis = ref<Basis>(savedMode === FIN_BASES.cash ? FIN_BASES.cash : FIN_BASES.accrual)
function setBasis(b: Basis): void {
  basis.value = b
  boardLSWrite('fmode', b)
}
const savedSeg = boardLSRead<string | null>('range', null)
const segKey = ref(SEGS.find((s) => s.key === savedSeg)?.key ?? seg0.key)
function setSeg(k: string): void {
  segKey.value = k
  boardLSWrite('range', k)
}
const seg = computed(() => SEGS.find((s) => s.key === segKey.value) ?? seg0)
const time = computed(() => finTime(seg.value.from, seg.value.to, basis.value))
const unitWord = computed(() => bucketWord(seg.value.from, seg.value.to))
// 时间维度三格: 统计收入/支出/利润 (利润负值标红)
const timeStrip = computed<KpiStripItem[]>(() => [
  { label: '统计收入', value: money2(time.value.income), icon: FileText, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '统计支出', value: money2(time.value.expense), icon: Send, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '统计利润', value: money2(time.value.income - time.value.expense), tone: time.value.income - time.value.expense < 0 ? 'down' : '', icon: TrendingUp, iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
])
// F14 现金流卡（仅现金流口径显示）：实付归集随时间维度区间（不跟业务筛选）+ 在途支出警示；
// F134 数据源换 expenseByProject（流水核销 > 单据挂载去重后按项目归集），「已归集到项目」= total − none
const cashPay = computed(() => {
  const agg = expenseByProject(paidExpenseRows(), seg.value.from, seg.value.to)
  return { toProj: agg.total - agg.none, nonProj: agg.none }
})
const pend = computed(() => pendingOut(seg.value.from, seg.value.to))

const inv = computed(() => finInvariant())
const invMargin = computed(() => inv.value.income === null ? '—'
  : `${inv.value.income > 0 && inv.value.profit !== null ? Math.round((inv.value.profit / inv.value.income) * 100) : 0}%`)
// 不变区三格: 历史收入/支出/利润 (利润负值标红, 毛利率并列副值)
const invStrip = computed<KpiStripItem[]>(() => [
  { label: '历史总收入', value: placeholder(inv.value.income, inv.value.incomeEntered), icon: FileText, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '历史总支出', value: money2(inv.value.expense), icon: Send, iconSoft: 'bg-accent-soft', iconText: 'text-accent' },
  { label: '历史总利润', value: placeholder(inv.value.profit, inv.value.incomeEntered), subs: [`毛利率 ${invMargin.value}`], tone: (inv.value.profit ?? 0) < 0 ? 'down' : '', icon: TrendingUp, iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
])
// F134 各类成本构成 = 全量历史三拆（不随业务筛选与时间窗），与上面按区间的 fin 是两张卡两个口径
const costRows = computed(() => finCostRows())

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
      key: 'basis',
      label: '口径',
      kind: 'select',
      value: basis.value,
      options: [
        { value: FIN_BASES.accrual, label: FIN_BASES.accrual },
        { value: FIN_BASES.cash, label: FIN_BASES.cash },
      ],
      onUpdate: (v) => setBasis(v as Basis),
    },
    {
      key: 'seg',
      label: '分段',
      kind: 'select',
      value: segKey.value,
      options: SEGS.map((s) => ({ value: s.key, label: s.label })),
      onUpdate: setSeg,
    },
  ],
  cols: RAIL_COLS.value,
  colFilters: railColFilters.value,
  facetLoader: railFacetLoader,
  onUpdateColFilters: onRailColFilters,
  onClearAll: reset,
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'boardfin-refresh', label: '刷新', icon: RotateCw, primary: true, onClick: refresh },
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

    <DataLoadBanner
      tag="settleUnified"
      :retry="reloadUnified"
    />
    <DataLoadBanner
      tag="finCash"
      :retry="reloadCash"
    />

    <!-- 筛选已迁入左侧 FilterRail（工单 07） -->
    <KpiStrip :items="finStrip" />
    <div class="flex items-center gap-1.5 text-[12.5px] text-ink-2">
      <Info class="h-3.5 w-3.5 shrink-0" />
      <span>当前口径： {{ applied.from }} ~ {{ applied.to }} · {{ scopeCount }} 个项目</span>
    </div>
    <div class="flex items-center gap-1.5 text-[12.5px] text-ink-2">
      <Info class="h-3.5 w-3.5 shrink-0" />
      <span>口径边界：{{ BOUNDARY.accrual }} · 其他应付 = 已终审（待付款/已付款）项目报销按费用归属月合计</span>
    </div>

    <!-- 图卡区 行1: 主 按客户收入 / 次 按项目支出（权责） -->
    <PaneRow template="split">
      <ChartCard title="按客户：项目应收">
        <BarList :rows="custIncRows" />
      </ChartCard>
      <ChartCard
        title="按项目：项目应付"
        note="供应商应付 + 其他应付"
      >
        <BarList :rows="projExpRows" />
      </ChartCard>
    </PaneRow>

    <!-- 行2: 按项目经理利润 -->
    <PaneRow template="full">
      <ChartCard title="按项目经理：项目结余">
        <BarList :rows="pmProfitRows" />
      </ChartCard>
    </PaneRow>

    <!-- 行3: 支出归集（实付口径）F134：逐项目柱 + 末行非项目（SRC paidRows 同式），与行1「按项目：支出」是两个口径 -->
    <PaneRow template="full">
      <ChartCard
        title="支出总量 · 按项目归集"
        :note="BOUNDARY.paid"
      >
        <BarList
          :rows="payRows.rows"
          empty="当前区间还没有已核销的支出"
        />
      </ChartCard>
    </PaneRow>

    <!-- 行4: 利润总量 · 按项目汇总 (左表格子件 + 右双向条形图) -->
    <PaneRow template="split">
      <ProfitSummaryTable
        :rows="profitRows"
        @pick="goProject"
      />
      <ChartCard
        title="利润总量 · 按项目"
      >
        <BidirBarList
          class="mt-1"
          :rows="profitRows"
        />
      </ChartCard>
    </PaneRow>

    <KpiStrip :items="timeStrip" />
    <PaneRow template="full">
      <ChartCard
        :title="`${unitWord}：收入 / 支出 / 当期利润`"
        :note="basis === FIN_BASES.accrual ? BOUNDARY.accrual : BOUNDARY.paid"
      >
        <FinComboChart
          :income="time.incRows"
          :expense="time.expRows"
          :profit="time.profitRows"
          :basis="basis"
        />
      </ChartCard>
    </PaneRow>
    <PaneRow template="full">
      <ChartCard
        title="各类成本构成"
        :note="BOUNDARY.paid"
      >
        <BarList
          :rows="costRows"
          empty="还没有已付款的支出"
        />
      </ChartCard>
    </PaneRow>

    <!-- F14 现金流口径：支出归集卡 + 在途支出警示条（权责口径不显示） -->
    <template v-if="basis === FIN_BASES.cash">
      <PaneRow template="full">
        <ChartCard
          title="支出归集 · 项目 vs 非项目"
          :note="BOUNDARY.paid"
        >
          <BarList
            :rows="[
              { label: '已归集到项目', value: cashPay.toProj },
              { label: '非项目支出', value: cashPay.nonProj },
            ]"
          />
          <div class="mt-3 flex items-start gap-2 rounded-[8px] bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-warn">
            <TriangleAlert class="mt-[3px] h-3.5 w-3.5 shrink-0" />
            <span><b>在途支出 {{ money2(pend.amount) }}</b>（报销 {{ pend.reimN }} 笔 / 结算单 {{ pend.billN }} 张 / 工资代付 {{ pend.payrollN }} 笔）</span>
          </div>
        </ChartCard>
      </PaneRow>
    </template>

    <!-- 不变区: 历史总量 (口径固定, 不随筛选与时间窗) -->
    <KpiStrip :items="invStrip" />
  </div>
</template>
