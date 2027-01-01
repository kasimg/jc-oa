<script setup lang="ts">
// 员工中心「主页」（05 号工单 / ADR 0031）：
// - 通栏湖蓝→湖青渐变绩效收入卡（仅审批通过计入正式绩效金额）
// - 100% 全宽逐日绩效折线图
// - 同项目 × 同计价每日产量柱图 + 个人日均 / 同计价日均双虚线
// - Top 3 / 5 / 10 排行（仅展示产量，绝不暴露他人绩效金额与基本工资）
// - 已领取任务列表
import { computed, onMounted, ref, watch } from 'vue'
import { CalendarDays, ChevronLeft, ChevronRight, ClipboardList, Trophy } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { activeBaseId } from '../../context'
import { currentMonthKey, shiftMonthKey } from '../scheduling/schedulingModel'
import { fetchEmployeeHome } from '../reports/reportApi'
import { formatMetricNum, type YieldReportRecord } from '../reports/reportModel'
import {
  buildDailyPerfSeries,
  buildDailyYieldComparison,
  buildTopRankings,
  computeEmployeeHomeSummary,
  type ClaimedTaskBrief,
  type TopRankEntry,
} from './employeeHomeModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'

const auth = useAuthStore()
const currentUserId = computed(() => String(auth.account?.id ?? ''))
const currentUserName = computed(() => auth.account?.name ?? auth.account?.user ?? '我')

const monthKey = ref(currentMonthKey())
const topN = ref<3 | 5 | 10>(5)
const selectedComboKey = ref('')

const myRecords = ref<YieldReportRecord[]>([])
const peerYieldRecords = ref<YieldReportRecord[]>([])
const claimedTasks = ref<ClaimedTaskBrief[]>([])
const serverRankings = ref<TopRankEntry[]>([])
const loading = ref(false)
const loadError = ref('')

const summary = computed(() => computeEmployeeHomeSummary(myRecords.value, currentUserId.value))

const allDates = computed(() => {
  const [y, m] = monthKey.value.split('-').map(Number)
  if (!y || !m) return []
  const days = new Date(y, m, 0).getDate()
  return Array.from({ length: days }, (_, i) => `${monthKey.value}-${String(i + 1).padStart(2, '0')}`)
})

const dailyPerfSeries = computed(() =>
  buildDailyPerfSeries(myRecords.value, currentUserId.value, allDates.value),
)

const perfLineGeometry = computed(() => {
  const pts = dailyPerfSeries.value
  const w = 960
  const h = 160
  const padX = 28
  const padY = 18
  const maxVal = Math.max(1, ...pts.map((p) => p.perfAmount))
  const stepX = pts.length > 1 ? (w - padX * 2) / (pts.length - 1) : 0
  const coords = pts.map((p, i) => ({
    x: padX + i * stepX,
    y: h - padY - (p.perfAmount / maxVal) * (h - padY * 2),
    date: p.date,
    val: p.perfAmount,
  }))
  const polyline = coords.map((c) => `${c.x.toFixed(1)},${c.y.toFixed(1)}`).join(' ')
  return { w, h, padX, padY, maxVal, coords, polyline }
})

const comboOptions = computed(() => {
  const map = new Map<string, { key: string; projectId: string; pricingDetailId: string; label: string }>()
  for (const r of [...myRecords.value, ...peerYieldRecords.value]) {
    const key = `${r.projectId}::${r.pricingDetailId}`
    if (!map.has(key)) {
      map.set(key, {
        key,
        projectId: r.projectId,
        pricingDetailId: r.pricingDetailId,
        label: `${r.projectName} · ${r.pricingDetailLabel}`,
      })
    }
  }
  return Array.from(map.values())
})

watch(comboOptions, (opts) => {
  const first = opts[0]
  if (first && !opts.some((o) => o.key === selectedComboKey.value)) {
    selectedComboKey.value = first.key
  }
})

const selectedCombo = computed(() =>
  comboOptions.value.find((o) => o.key === selectedComboKey.value) ?? null,
)

const combinedForYieldOnly = computed<YieldReportRecord[]>(() => [
  ...myRecords.value.map((r) => ({ ...r, perfAmount: null })),
  ...peerYieldRecords.value.map((r) => ({ ...r, perfAmount: null })),
])

const yieldComparison = computed(() => {
  if (!selectedCombo.value) {
    return { projectId: '', pricingDetailId: '', unit: '', points: [], personalDailyAvg: 0, groupDailyAvg: 0 }
  }
  return buildDailyYieldComparison(
    combinedForYieldOnly.value,
    currentUserId.value,
    selectedCombo.value.projectId,
    selectedCombo.value.pricingDetailId,
  )
})

const barChartGeometry = computed(() => {
  const comp = yieldComparison.value
  const w = 620
  const h = 190
  const padX = 28
  const padY = 20
  const maxVal = Math.max(
    1,
    comp.personalDailyAvg,
    comp.groupDailyAvg,
    ...comp.points.map((p) => Math.max(p.personalYield, p.groupAvgYield)),
  )
  const count = Math.max(1, comp.points.length)
  const slotW = (w - padX * 2) / count
  const barW = Math.min(28, Math.max(8, slotW * 0.62))
  const toY = (v: number): number => h - padY - (v / maxVal) * (h - padY * 2)
  const bars = comp.points.map((p, i) => ({
    date: p.date,
    val: p.personalYield,
    x: padX + i * slotW + (slotW - barW) / 2,
    y: toY(p.personalYield),
    height: Math.max(0, h - padY - toY(p.personalYield)),
    width: barW,
  }))
  return {
    w,
    h,
    padX,
    padY,
    bars,
    personalAvgY: toY(comp.personalDailyAvg),
    groupAvgY: toY(comp.groupDailyAvg),
  }
})

const rankings = computed<TopRankEntry[]>(() => {
  if (selectedCombo.value) {
    const computedRanks = buildTopRankings(
      combinedForYieldOnly.value,
      selectedCombo.value.projectId,
      selectedCombo.value.pricingDetailId,
      topN.value,
    )
    if (computedRanks.length > 0) return computedRanks
  }
  return serverRankings.value.slice(0, topN.value)
})

function stepMonth(delta: number): void {
  monthKey.value = shiftMonthKey(monthKey.value, delta)
}

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    myRecords.value = []
    peerYieldRecords.value = []
    claimedTasks.value = []
    serverRankings.value = []
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchEmployeeHome({ baseId, month: monthKey.value, topN: topN.value })
    myRecords.value = data.records
    peerYieldRecords.value = data.peerYieldRecords
    claimedTasks.value = data.claimedTasks
    serverRankings.value = data.topRankings
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '加载员工主页失败'
  } finally {
    loading.value = false
  }
}

watch([activeBaseId, monthKey], () => {
  void loadData()
})

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div class="h-full overflow-auto bg-panel p-4">
    <div class="mx-auto max-w-[1320px] space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 class="text-[16px] font-semibold text-ink">
            主页 · {{ currentUserName }}
          </h1>
          <p class="mt-0.5 text-[12px] text-ink-3">
            仅展示本人审批通过的正式绩效金额；同计价排行严格仅展示产量，不含他人绩效金额与基本工资
          </p>
        </div>

        <div class="inline-flex items-center rounded-md border border-line bg-bg">
          <button
            type="button"
            class="flex h-8 w-8 items-center justify-center text-ink-2 hover:bg-panel-2"
            title="上个月"
            @click="stepMonth(-1)"
          >
            <ChevronLeft class="h-4 w-4" />
          </button>
          <label class="inline-flex items-center gap-1.5 border-x border-line px-2.5 text-[12.5px] font-medium text-ink">
            <CalendarDays class="h-3.5 w-3.5 text-accent" />
            <OaDateField
              v-model="monthKey"
              kind="month"
              class="h-9 w-full"
              aria-label="选择统计月份"
            />
          </label>
          <button
            type="button"
            class="flex h-8 w-8 items-center justify-center text-ink-2 hover:bg-panel-2"
            title="下个月"
            @click="stepMonth(1)"
          >
            <ChevronRight class="h-4 w-4" />
          </button>
        </div>
      </div>

      <div
        v-if="loadError"
        class="rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
      >
        {{ loadError }}
      </div>

      <!-- 通栏湖蓝 → 湖青渐变绩效收入卡 -->
      <section
        class="rounded-2xl p-5 text-on-accent shadow-card"
        style="background: linear-gradient(135deg, #0b6fa8 0%, #0d9488 100%);"
      >
        <div class="flex flex-wrap items-end justify-between gap-4">
          <div>
            <div class="text-[12.5px] font-medium text-on-accent/85">
              {{ monthKey }} 本人已审正式绩效收入
            </div>
            <div class="mt-1 font-mono text-[32px] font-bold leading-none tracking-tight">
              ¥{{ formatMetricNum(summary.approvedPerfAmount) }}
            </div>
            <div class="mt-2 text-[12px] text-on-accent/80">
              审批通过即正式入账 · 不含基本工资
            </div>
          </div>

          <div class="grid grid-cols-3 gap-5 border-t border-white/20 pt-3 sm:border-l sm:border-t-0 sm:pl-6 sm:pt-0">
            <div>
              <div class="text-[11.5px] text-on-accent/80">
                已审工时
              </div>
              <div class="mt-0.5 font-mono text-[20px] font-semibold">
                {{ formatMetricNum(summary.approvedHours) }}h
              </div>
            </div>
            <div>
              <div class="text-[11.5px] text-on-accent/80">
                已审产量
              </div>
              <div class="mt-0.5 font-mono text-[20px] font-semibold">
                {{ formatMetricNum(summary.approvedYield) }}
              </div>
            </div>
            <div>
              <div class="text-[11.5px] text-on-accent/80">
                在途待审（单列）
              </div>
              <div class="mt-0.5 font-mono text-[20px] font-semibold">
                {{ summary.pendingCount }} 条
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- 100% 全宽逐日绩效折线图 -->
      <section class="rounded-xl border border-line bg-bg p-4">
        <div class="mb-2 flex items-center justify-between">
          <h2 class="text-[13.5px] font-semibold text-ink">
            逐日绩效趋势（已审正式）
          </h2>
          <span class="text-[11.5px] text-ink-3">单位：元</span>
        </div>
        <div class="w-full overflow-x-auto">
          <svg
            :viewBox="`0 0 ${perfLineGeometry.w} ${perfLineGeometry.h}`"
            class="h-[168px] w-full"
            preserveAspectRatio="none"
            aria-label="逐日绩效折线图"
          >
            <line
              :x1="perfLineGeometry.padX"
              :x2="perfLineGeometry.w - perfLineGeometry.padX"
              :y1="perfLineGeometry.h - perfLineGeometry.padY"
              :y2="perfLineGeometry.h - perfLineGeometry.padY"
              stroke="#e2e8f0"
              stroke-width="1"
            />
            <polyline
              v-if="perfLineGeometry.polyline"
              :points="perfLineGeometry.polyline"
              fill="none"
              stroke="#0b6fa8"
              stroke-width="2.2"
              stroke-linejoin="round"
              stroke-linecap="round"
            />
            <circle
              v-for="c in perfLineGeometry.coords.filter((pt) => pt.val > 0)"
              :key="c.date"
              :cx="c.x"
              :cy="c.y"
              r="3.2"
              fill="#0d9488"
            >
              <title>{{ c.date }}：¥{{ formatMetricNum(c.val) }}</title>
            </circle>
          </svg>
        </div>
      </section>

      <!-- 下方双栏：同项目×同计价每日产量柱图（双虚线） + Top 3/5/10 产量排行 -->
      <div class="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <section class="rounded-xl border border-line bg-bg p-4 lg:col-span-8">
          <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 class="text-[13.5px] font-semibold text-ink">
                同项目 × 同计价每日产量
              </h2>
              <p class="mt-0.5 text-[11.5px] text-ink-3">
                个人日均：<strong class="font-mono text-accent">{{ formatMetricNum(yieldComparison.personalDailyAvg) }}</strong>
                · 同计价日均：<strong class="font-mono text-warn">{{ formatMetricNum(yieldComparison.groupDailyAvg) }}</strong>
                <span v-if="yieldComparison.unit">（{{ yieldComparison.unit }}）</span>
              </p>
            </div>
            <OaSelect
              :model-value="selectedComboKey"
              size="md"
              :options="[{ v: '', t: '暂无项目计价数据' }, ...(comboOptions).map(opt => ({ v: opt.key, t: opt.label }))]"
              placeholder="暂无项目计价数据"
              @update:model-value="(v) => { selectedComboKey = v as never }"
            />
          </div>

          <div
            v-if="yieldComparison.points.length === 0"
            class="flex h-[180px] items-center justify-center text-[12.5px] text-ink-3"
          >
            {{ loading ? '加载中…' : '当前维度暂无已审批产量记录' }}
          </div>
          <div
            v-else
            class="overflow-x-auto"
          >
            <svg
              :viewBox="`0 0 ${barChartGeometry.w} ${barChartGeometry.h}`"
              class="h-[190px] w-full"
              aria-label="同项目同计价每日产量柱图"
            >
              <line
                :x1="barChartGeometry.padX"
                :x2="barChartGeometry.w - barChartGeometry.padX"
                :y1="barChartGeometry.h - barChartGeometry.padY"
                :y2="barChartGeometry.h - barChartGeometry.padY"
                stroke="#e2e8f0"
                stroke-width="1"
              />
              <!-- 个人日均虚线 -->
              <line
                :x1="barChartGeometry.padX"
                :x2="barChartGeometry.w - barChartGeometry.padX"
                :y1="barChartGeometry.personalAvgY"
                :y2="barChartGeometry.personalAvgY"
                stroke="#0b6fa8"
                stroke-width="1.5"
                stroke-dasharray="5 4"
              />
              <!-- 同计价日均虚线 -->
              <line
                :x1="barChartGeometry.padX"
                :x2="barChartGeometry.w - barChartGeometry.padX"
                :y1="barChartGeometry.groupAvgY"
                :y2="barChartGeometry.groupAvgY"
                stroke="#d97706"
                stroke-width="1.5"
                stroke-dasharray="4 4"
              />
              <rect
                v-for="bar in barChartGeometry.bars"
                :key="bar.date"
                :x="bar.x"
                :y="bar.y"
                :width="bar.width"
                :height="bar.height"
                rx="3"
                fill="#0b6fa8"
                fill-opacity="0.82"
              >
                <title>{{ bar.date }}：{{ formatMetricNum(bar.val) }}{{ yieldComparison.unit }}</title>
              </rect>
            </svg>
          </div>
        </section>

        <!-- Top 3/5/10 排行（严禁暴露他人绩效金额） -->
        <section class="rounded-xl border border-line bg-bg p-4 lg:col-span-4">
          <div class="mb-3 flex items-center justify-between gap-2">
            <h2 class="flex items-center gap-1.5 text-[13.5px] font-semibold text-ink">
              <Trophy class="h-4 w-4 text-warn" />
              <span>产量排行（仅产量）</span>
            </h2>
            <div class="inline-flex rounded-md border border-line bg-panel-2 p-0.5 text-[11.5px]">
              <button
                v-for="n in ([3, 5, 10] as const)"
                :key="n"
                type="button"
                class="rounded px-2 py-0.5 font-medium"
                :class="topN === n ? 'bg-bg text-accent shadow-card' : 'text-ink-3'"
                @click="topN = n"
              >
                Top {{ n }}
              </button>
            </div>
          </div>

          <div
            v-if="rankings.length === 0"
            class="py-10 text-center text-[12.5px] text-ink-3"
          >
            暂无同计价产量排行数据
          </div>
          <ol
            v-else
            class="space-y-2"
          >
            <li
              v-for="item in rankings"
              :key="item.userId"
              class="flex items-center justify-between rounded-lg border border-line/70 px-3 py-2 text-[12.5px]"
              :class="item.userId === currentUserId ? 'bg-accent-soft/60 border-accent/30' : 'bg-panel-2/30'"
            >
              <div class="flex items-center gap-2.5">
                <span
                  class="inline-flex h-5 w-5 items-center justify-center rounded-full font-mono text-[11px] font-semibold"
                  :class="item.rank <= 3 ? 'bg-warn-soft text-warn' : 'bg-panel-2 text-ink-2'"
                >
                  {{ item.rank }}
                </span>
                <span class="font-medium text-ink">
                  {{ item.userName }}
                  <span
                    v-if="item.userId === currentUserId"
                    class="ml-1 text-[11px] text-accent"
                  >（我）</span>
                </span>
              </div>
              <span class="font-mono font-semibold text-ink">
                {{ formatMetricNum(item.approvedYield) }}
                <span class="text-[11px] font-normal text-ink-3">{{ item.unit }}</span>
              </span>
            </li>
          </ol>
        </section>
      </div>

      <!-- 已领取任务列表 -->
      <section class="rounded-xl border border-line bg-bg p-4">
        <div class="mb-3 flex items-center justify-between">
          <h2 class="flex items-center gap-1.5 text-[13.5px] font-semibold text-ink">
            <ClipboardList class="h-4 w-4 text-accent" />
            <span>已领取任务（{{ claimedTasks.length }}）</span>
          </h2>
        </div>

        <div
          v-if="claimedTasks.length === 0"
          class="py-8 text-center text-[12.5px] text-ink-3"
        >
          暂未领取基地任务，可前往「基地任务」批量领取
        </div>
        <div
          v-else
          class="overflow-x-auto"
        >
          <table class="w-full border-collapse text-left text-[12.5px]">
            <thead>
              <tr class="border-b border-line text-[11.5px] text-ink-3">
                <th class="px-3 py-2 font-medium">
                  项目
                </th>
                <th class="px-3 py-2 font-medium">
                  计价明细
                </th>
                <th class="px-3 py-2 font-medium">
                  任务名称
                </th>
                <th class="px-3 py-2 font-medium">
                  任务负责人
                </th>
                <th class="px-3 py-2 font-medium">
                  领取日期
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="task in claimedTasks"
                :key="task.taskId"
                class="border-b border-line/60 hover:bg-panel-2/40"
              >
                <td class="px-3 py-2 font-medium text-ink">
                  {{ task.projectCode ? `${task.projectCode} ${task.projectName}` : task.projectName }}
                </td>
                <td class="px-3 py-2 text-ink-2">
                  {{ task.pricingDetailLabel }}
                </td>
                <td class="px-3 py-2 text-ink">
                  {{ task.taskTitle }}
                </td>
                <td class="px-3 py-2 text-ink-2">
                  {{ task.ownerName || '—' }}
                </td>
                <td class="px-3 py-2 font-mono text-ink-3">
                  {{ task.claimDate || '—' }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>
  </div>
</template>
