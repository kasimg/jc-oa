<script setup lang="ts">
// 统计总览 /statsummary — 统计分析五子页之首 (契约照 server com.jc.oa.stats + personnel)
// 吃 data/personnelStatistics 的聚合: 部门/用工性质分布 + 24 月入离趋势。
// 本页只取「近 6 月」做概览, 完整窗口在同组「入离趋势 / 年度分析」页; 纯读, 零写动作。
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight, BarChart3, Users } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  PERSONNEL_STATISTICS, ensureStatisticsBoot, resetStatisticsBoot,
  share, trendTotals, workTypeCount,
} from '@/data/personnelStatistics'
import { INTERN_WORK_TYPE } from '@/data/personnel'
import { intFmt } from '@/utils/format'

const loading = ref(true)
// KeepAlive 全缓存: 首启与每次露面都重拉 (reset 作废单飞备忘再 boot), 不另挂 onMounted 双触发;
// 露面重拉期间旧数保持展示, 落位即换。
async function load(): Promise<void> {
  resetStatisticsBoot()
  try {
    await ensureStatisticsBoot()
  } finally {
    loading.value = false
  }
}
useKeepAliveRefresh(() => void load())

const dashboard = computed(() => PERSONNEL_STATISTICS.dashboard)

const internCount = computed(() => workTypeCount(dashboard.value.workTypeDistribution, INTERN_WORK_TYPE))
const recentTrend = computed(() => dashboard.value.hireLeaveTrend.slice(-6))
const recentTotals = computed(() => trendTotals(recentTrend.value))
const currentMonth = computed(() => dashboard.value.hireLeaveTrend.at(-1) ?? null)

const trendMax = computed(() => Math.max(
  1, ...recentTrend.value.map((p) => Math.max(p.hireCount, p.leaveCount)),
))
function barHeight(v: number): string {
  return `${Math.round((v / trendMax.value) * 100)}%`
}
function monthLabel(m: string): string {
  return /^\d{4}-\d{2}$/.test(m) ? `${Number(m.slice(5))}月` : m
}

const topDepts = computed(() => dashboard.value.deptDistribution.slice(0, 5))
const deptMax = computed(() => Math.max(1, ...topDepts.value.map((d) => d.count)))
const workTypeTotal = computed(() => dashboard.value.workTypeDistribution.reduce((n, w) => n + w.count, 0))
const workTypeMax = computed(() => Math.max(1, ...dashboard.value.workTypeDistribution.map((w) => w.count)))

const LINKS = [
  { path: '/statdistribution', title: '人员构成' },
  { path: '/stattrend', title: '入离趋势' },
  { path: '/statannual', title: '年度分析' },
  { path: '/statreport', title: '人事报表' },
]
</script>

<template>
  <div class="space-y-4">
    <DataLoadBanner
      tag="personnelStatistics"
      :retry="ensureStatisticsBoot"
    />

    <div
      v-if="loading"
      class="card px-4 py-10 text-center text-[12.5px] text-ink-3"
    >
      正在读取统计…
    </div>

    <template v-else>
      <div class="grid grid-cols-1 items-start gap-4 xl:grid-cols-2">
        <!-- 近 6 月入离趋势 -->
        <div class="card">
          <div class="flex items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
            <BarChart3 class="h-4 w-4 text-accent" />
            <span class="text-[15px] font-bold">近 6 个月入职 / 离职</span>
            <span class="ml-auto text-[12.5px] text-ink-3">
              本月入职 {{ intFmt(currentMonth?.hireCount ?? 0) }} · 离职 {{ intFmt(currentMonth?.leaveCount ?? 0) }}
            </span>
          </div>
          <div
            v-if="!recentTrend.length"
            class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
          >
            还没有趋势数据。
          </div>
          <div
            v-else
            class="px-[18px] pb-4 pt-5"
          >
            <div class="flex h-[160px] items-end gap-5">
              <div
                v-for="p in recentTrend"
                :key="p.month"
                class="flex h-full flex-1 flex-col justify-end"
              >
                <div class="flex h-full items-end justify-center gap-[6px]">
                  <div
                    class="w-[20px] rounded-t-[4px] bg-up"
                    :style="{ height: barHeight(p.hireCount) }"
                    :title="`${p.month} 入职：${intFmt(p.hireCount)} 人`"
                  />
                  <div
                    class="w-[20px] rounded-t-[4px] bg-down"
                    :style="{ height: barHeight(p.leaveCount) }"
                    :title="`${p.month} 离职：${intFmt(p.leaveCount)} 人`"
                  />
                </div>
                <div class="mt-2 text-center text-[12px] text-ink-3">
                  {{ monthLabel(p.month) }}
                </div>
              </div>
            </div>
            <div class="mt-3 flex items-center justify-between border-t border-line pt-3 text-[12.5px] text-ink-3">
              <span>六个月入职合计 <b class="num text-ink-2">{{ intFmt(recentTotals.hire) }}</b> 人</span>
              <span>离职合计 <b class="num text-ink-2">{{ intFmt(recentTotals.leave) }}</b> 人</span>
            </div>
          </div>
        </div>

        <!-- 部门 Top5 -->
        <div class="card">
          <div class="flex items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
            <Users class="h-4 w-4 text-accent" />
            <span class="text-[15px] font-bold">部门在职人数 Top 5</span>
            <span class="ml-auto text-[12.5px] text-ink-3">共 {{ dashboard.deptDistribution.length }} 个部门</span>
          </div>
          <div
            v-if="!topDepts.length"
            class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
          >
            部门维度还没有在职记录。
          </div>
          <div
            v-else
            class="space-y-3 px-[18px] py-4"
          >
            <div
              v-for="d in topDepts"
              :key="d.departmentId || 'none'"
              class="flex items-center gap-3"
            >
              <span
                class="w-[96px] shrink-0 truncate text-[12.5px] text-ink-2"
                :title="d.departmentName"
              >
                {{ d.departmentName || '未挂部门' }}
              </span>
              <span class="h-2.5 flex-1 overflow-hidden rounded-[3px] bg-panel-2">
                <span
                  class="block h-full rounded-[3px] bg-accent"
                  :style="{ width: `${Math.round((d.count / deptMax) * 100)}%` }"
                />
              </span>
              <span class="num w-8 shrink-0 text-right text-[13px] font-semibold">{{ intFmt(d.count) }}</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 用工性质 -->
      <div class="card">
        <div class="flex flex-wrap items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
          <span class="text-[15px] font-bold">在职用工性质结构</span>
          <span class="text-[12.5px] text-ink-3">在职 {{ intFmt(workTypeTotal) }} 人，实习生 {{ intFmt(internCount) }} 人</span>
          <RouterLink
            to="/statdistribution"
            class="ml-auto flex items-center gap-1 text-[12.5px] text-accent"
          >
            看完整结构<ArrowRight class="h-3.5 w-3.5" />
          </RouterLink>
        </div>
        <div class="grid grid-cols-1 gap-x-8 gap-y-3 px-[18px] py-4 md:grid-cols-2">
          <div
            v-for="w in dashboard.workTypeDistribution"
            :key="w.workType"
            class="flex items-center gap-3"
          >
            <span class="w-16 shrink-0 text-[12.5px] text-ink-2">{{ w.workTypeText }}</span>
            <span class="h-2.5 flex-1 overflow-hidden rounded-[3px] bg-panel-2">
              <span
                class="block h-full rounded-[3px] bg-info"
                :style="{ width: `${Math.round((w.count / workTypeMax) * 100)}%` }"
              />
            </span>
            <span class="num w-14 shrink-0 text-right text-[13px] font-semibold">
              {{ intFmt(w.count) }} <span class="text-[11px] font-normal text-ink-3">{{ share(w.count, workTypeTotal) }}%</span>
            </span>
          </div>
        </div>
      </div>

      <!-- 专题入口 -->
      <div class="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-4">
        <RouterLink
          v-for="l in LINKS"
          :key="l.path"
          :to="l.path"
          class="card px-4 py-3 transition hover:border-accent"
        >
          <div class="flex items-center gap-1.5 text-[13px] font-semibold text-ink">
            {{ l.title }}<ArrowRight class="h-3.5 w-3.5 text-accent" />
          </div>
        </RouterLink>
      </div>
    </template>
  </div>
</template>
