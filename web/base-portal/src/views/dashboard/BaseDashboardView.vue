<script setup lang="ts">
// 基地看板（05 号工单 / ADR 0031）：
// - 仅任务负责人及以上角色可见（普通员工路由拦截并在页内兜底阻断）
// - 按自身数据域查看全维度经营/产量分析（任务负责人仅看名下任务域）
// - 严格不含基本工资与实发工资
import { computed, onMounted, ref, watch } from 'vue'
import { CalendarDays, ChevronLeft, ChevronRight, ShieldAlert } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import type { GridColumn } from '../../components/gridModel'
import { activeBaseId, portalContext } from '../../context'
import { currentMonthKey, shiftMonthKey } from '../scheduling/schedulingModel'
import { fetchBaseDashboard } from '../reports/reportApi'
import {
  filterYieldReportRecordsByRole,
  formatMetricNum,
  type YieldReportRecord,
} from '../reports/reportModel'
import {
  buildDashboardDailyTrend,
  buildDashboardSummary,
  buildProjectPricingBreakdown,
  canViewBaseDashboard,
  type ProjectPricingBreakdownRow,
} from './dashboardModel'
import OaDateField from '@/components/OaDateField.vue'

const auth = useAuthStore()
const currentUserId = computed(() => String(auth.account?.id ?? ''))
const portalRole = computed(() => portalContext.value?.portalRole ?? 'employee')
const allowed = computed(() => canViewBaseDashboard(portalRole.value))

const monthKey = ref(currentMonthKey())
const rawRecords = ref<YieldReportRecord[]>([])
const loading = ref(false)
const loadError = ref('')

const scopedRecords = computed(() =>
  filterYieldReportRecordsByRole(rawRecords.value, portalRole.value, currentUserId.value),
)

const summary = computed(() => buildDashboardSummary(scopedRecords.value))
const breakdownRows = computed(() => buildProjectPricingBreakdown(scopedRecords.value))
const dailyTrend = computed(() => buildDashboardDailyTrend(scopedRecords.value))

const columns: GridColumn<ProjectPricingBreakdownRow>[] = [
  { key: 'projectName', label: '项目名称', width: 180, sticky: 'left', stickyOffset: 0, totalLabel: '合计' },
  { key: 'pricingDetailLabel', label: '计价明细', width: 140 },
  { key: 'activeUsers', label: '参与人数', width: 88, align: 'right', mono: true },
  { key: 'approvedHours', label: '已审工时(h)', width: 100, align: 'right', mono: true, sumTotal: true },
  { key: 'approvedYield', label: '已审正式产量', width: 112, align: 'right', mono: true, sumTotal: true },
  { key: 'approvedPerfAmount', label: '已审绩效额(元)', width: 124, align: 'right', mono: true, sumTotal: true },
  { key: 'pendingCount', label: '待审条数', width: 88, align: 'right', mono: true, sumTotal: true },
  { key: 'rejectedCount', label: '驳回条数', width: 88, align: 'right', mono: true, sumTotal: true },
]

const trendGeometry = computed(() => {
  const pts = dailyTrend.value
  const w = 960
  const h = 156
  const padX = 28
  const padY = 18
  const maxVal = Math.max(1, ...pts.map((p) => p.approvedYield))
  const count = Math.max(1, pts.length)
  const slotW = (w - padX * 2) / count
  const barW = Math.min(32, Math.max(8, slotW * 0.62))
  const bars = pts.map((p, i) => {
    const barH = (p.approvedYield / maxVal) * (h - padY * 2)
    return {
      date: p.date,
      yield: p.approvedYield,
      perf: p.approvedPerfAmount,
      x: padX + i * slotW + (slotW - barW) / 2,
      y: h - padY - barH,
      w: barW,
      h: Math.max(0, barH),
    }
  })
  return { w, h, padX, padY, bars }
})

function stepMonth(delta: number): void {
  monthKey.value = shiftMonthKey(monthKey.value, delta)
}

async function loadData(): Promise<void> {
  if (!allowed.value) {
    rawRecords.value = []
    return
  }
  const baseId = activeBaseId.value
  if (!baseId) {
    rawRecords.value = []
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    rawRecords.value = await fetchBaseDashboard({ baseId, month: monthKey.value })
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '加载基地看板失败'
    rawRecords.value = []
  } finally {
    loading.value = false
  }
}

watch([activeBaseId, monthKey, allowed], () => {
  void loadData()
})

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div class="h-full overflow-auto bg-panel p-4">
    <div
      v-if="!allowed"
      class="mx-auto mt-16 max-w-[460px] rounded-xl border border-warn/30 bg-warn-soft p-6 text-center text-warn"
    >
      <ShieldAlert class="mx-auto mb-2 h-8 w-8" />
      <h1 class="text-[15px] font-semibold">
        无权访问基地看板
      </h1>
      <p class="mt-1 text-[12.5px]">
        基地看板仅限任务负责人、基地负责人与总部兼管角色查看。
      </p>
    </div>

    <div
      v-else
      class="mx-auto max-w-[1320px] space-y-4"
    >
      <header class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 class="text-[16px] font-semibold text-ink">
            基地看板
          </h1>
          <p class="mt-0.5 text-[12px] text-ink-3">
            按当前角色数据域汇总正式产量与项目绩效 · <strong>不含基本工资与实发工资</strong>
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
              aria-label="选择看板月份"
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
      </header>

      <div
        v-if="loadError"
        class="rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
      >
        {{ loadError }}
      </div>

      <!-- KPI 核心卡片（绝不含基本工资与实发工资） -->
      <section class="grid grid-cols-2 gap-3 lg:grid-cols-5">
        <div class="rounded-xl border border-line bg-bg p-3.5">
          <div class="text-[11.5px] text-ink-3">
            已审正式产量
          </div>
          <div class="mt-1 font-mono text-[22px] font-semibold text-up">
            {{ formatMetricNum(summary.approvedYield) }}
          </div>
        </div>
        <div class="rounded-xl border border-line bg-bg p-3.5">
          <div class="text-[11.5px] text-ink-3">
            已审绩效总额（不含工资）
          </div>
          <div class="mt-1 font-mono text-[22px] font-semibold text-accent">
            ¥{{ formatMetricNum(summary.approvedPerfAmount) }}
          </div>
        </div>
        <div class="rounded-xl border border-line bg-bg p-3.5">
          <div class="text-[11.5px] text-ink-3">
            已审工时
          </div>
          <div class="mt-1 font-mono text-[22px] font-semibold text-ink">
            {{ formatMetricNum(summary.approvedHours) }}h
          </div>
        </div>
        <div class="rounded-xl border border-line bg-bg p-3.5">
          <div class="text-[11.5px] text-ink-3">
            在途待审 / 已驳回
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold">
            <span class="text-warn">{{ summary.pendingCount }}</span>
            <span class="mx-1 text-ink-3">/</span>
            <span class="text-down">{{ summary.rejectedCount }}</span>
          </div>
        </div>
        <div class="rounded-xl border border-line bg-bg p-3.5">
          <div class="text-[11.5px] text-ink-3">
            活跃项目 / 执行人
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-ink">
            {{ summary.activeProjects }} <span class="text-ink-3">/</span> {{ summary.activeUsers }}
          </div>
        </div>
      </section>

      <!-- 逐日正式产量趋势 -->
      <section class="rounded-xl border border-line bg-bg p-4">
        <div class="mb-2 flex items-center justify-between">
          <h2 class="text-[13.5px] font-semibold text-ink">
            逐日正式完成量趋势（仅审批通过）
          </h2>
          <span class="text-[11.5px] text-ink-3">{{ monthKey }}</span>
        </div>
        <div
          v-if="dailyTrend.length === 0"
          class="flex h-[140px] items-center justify-center text-[12.5px] text-ink-3"
        >
          {{ loading ? '加载中…' : '当月暂无已审批产量趋势数据' }}
        </div>
        <svg
          v-else
          :viewBox="`0 0 ${trendGeometry.w} ${trendGeometry.h}`"
          class="h-[156px] w-full"
          aria-label="基地看板逐日正式产量柱图"
        >
          <line
            :x1="trendGeometry.padX"
            :x2="trendGeometry.w - trendGeometry.padX"
            :y1="trendGeometry.h - trendGeometry.padY"
            :y2="trendGeometry.h - trendGeometry.padY"
            stroke="#e2e8f0"
            stroke-width="1"
          />
          <rect
            v-for="bar in trendGeometry.bars"
            :key="bar.date"
            :x="bar.x"
            :y="bar.y"
            :width="bar.w"
            :height="bar.h"
            rx="3"
            fill="#0b6fa8"
          >
            <title>{{ bar.date }}：产量 {{ formatMetricNum(bar.yield) }} / 绩效 ¥{{ formatMetricNum(bar.perf) }}</title>
          </rect>
        </svg>
      </section>

      <!-- 项目 × 计价明细分布表（复用公共网格） -->
      <section class="rounded-xl border border-line bg-bg p-4">
        <div class="mb-3 flex items-center justify-between">
          <h2 class="text-[13.5px] font-semibold text-ink">
            项目 × 计价维度分布（不含基本工资与实发工资）
          </h2>
        </div>
        <BasePortalGrid
          :columns="columns"
          :rows="breakdownRows"
          :row-key="(row) => row.rowKey"
          :show-footer="true"
          :loading="loading"
          empty-text="当月暂无项目计价汇总数据"
        />
      </section>
    </div>
  </div>
</template>
