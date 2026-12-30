<script setup lang="ts">
// 人事仪表盘 /report — 波次二仪表盘刀前端页 (契约照 server com.jc.oa.stats 实读实抄)
// 吃 GET /api/dashboard/personnel-stats 一个端点的三张清单: 部门在职人数分布 / 在职状态占比 /
// 近 6 个月入职·离职趋势。仓内没有图表库依赖, 按裁决用纯 CSS 条形/堆叠/柱状呈现, 不为这页新增依赖。
// 状态文案 (workStatusText) 单源在数据层→后端, 视图只映射色档 (照 personnel 页 STATUS_BADGE 先例)。
// 纯读聚合面: 本页零写动作; 换水失败 DataLoadBanner 显式警示 + 重试, 绝不回落假数据 (红线 G)。
import { computed, ref } from 'vue'
import { TrendingDown, TrendingUp, Users } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { PERSONNEL_STATS, ensureStatsBoot, resetStatsBoot } from '@/data/personnelDashboard'
import { statusBarClass } from '@/data/personnelRoster'
import { intFmt } from '@/utils/format'

/** 首屏换水标记: 在飞时各图出「正在读取」, 落位后空清单显空态文案 */
const loading = ref(true)
// KeepAlive 全缓存: 首启与每次露面都重拉 (reset 作废单飞备忘再 boot), 不另挂 onMounted 双触发;
// 露面重拉期间旧图保持展示, 落位即换 —— 失败照挂 BOOT_ERRORS 由 DataLoadBanner 警示。
async function load(): Promise<void> {
  resetStatsBoot()
  try {
    await ensureStatsBoot()
  } finally {
    loading.value = false
  }
}
useKeepAliveRefresh(() => void load())

// ──── 部门分布 (横向条形; 后端已按人数降序) ────

const deptMax = computed(() => Math.max(1, ...PERSONNEL_STATS.deptDistribution.map((d) => d.count)))
function deptWidth(count: number): string {
  return `${Math.round((count / deptMax.value) * 100)}%`
}

// ──── 在职状态占比 (堆叠条 + 图例; 后端出统计五档 -1/1/2/3/4, 不含放弃入职, 0 也出行) ────

/** 色档 (纯展示; 文案不吃这里): 单源 data/personnelRoster statusBarClass (刀3批5 顺修, 4 档按徽标口径灰) */
const statusTotal = computed(() => PERSONNEL_STATS.statusDistribution.reduce((n, s) => n + s.count, 0))
function statusShare(count: number): number {
  return statusTotal.value > 0 ? Math.round((count / statusTotal.value) * 100) : 0
}

// ──── 近 6 月入职/离职趋势 (成对柱状; 后端按月补零, 含当月) ────

const trendMax = computed(() => Math.max(
  1,
  ...PERSONNEL_STATS.hireLeaveTrend.map((p) => Math.max(p.hireCount, p.leaveCount)),
))
function barHeight(v: number): string {
  return `${Math.round((v / trendMax.value) * 100)}%`
}
/** 月标签只瘦身显示 (数字排版, 非状态文案): '2026-05' → '5月'; 形状不合预期就原样兜底 */
function monthLabel(m: string): string {
  return /^\d{4}-\d{2}$/.test(m) ? `${Number(m.slice(5))}月` : m
}
</script>

<template>
  <div class="space-y-4">
    <DataLoadBanner
      tag="personnelStats"
      :retry="ensureStatsBoot"
    />

    <div class="grid grid-cols-1 items-start gap-4 xl:grid-cols-2">
      <!-- 部门在职人数分布 -->
      <div class="card">
        <div class="flex items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
          <Users class="h-4 w-4 text-accent" />
          <span class="text-[15px] font-bold">部门在职人数分布</span>
        </div>
        <div
          v-if="loading"
          class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
        >
          正在读取…
        </div>
        <div
          v-else-if="!PERSONNEL_STATS.deptDistribution.length"
          class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
        >
          部门维度还没有在职记录，先有人再来看分布。
        </div>
        <div
          v-else
          class="space-y-3 px-[18px] py-4"
        >
          <div
            v-for="d in PERSONNEL_STATS.deptDistribution"
            :key="d.departmentId || 'none'"
            class="flex items-center gap-3"
          >
            <span
              class="w-[88px] shrink-0 truncate text-[12.5px] text-ink-2"
              :title="d.departmentName"
            >{{ d.departmentName }}</span>
            <span class="h-2.5 flex-1 overflow-hidden rounded-[3px] bg-panel-2">
              <span
                class="block h-full rounded-[3px] bg-accent transition-[width]"
                :style="{ width: deptWidth(d.count) }"
              />
            </span>
            <span class="num w-8 shrink-0 text-right text-[13px] font-semibold">{{ intFmt(d.count) }}</span>
          </div>
        </div>
      </div>

      <!-- 在职状态占比 -->
      <div class="card">
        <div class="flex items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
          <Users class="h-4 w-4 text-accent" />
          <span class="text-[15px] font-bold">在职状态占比</span>
        </div>
        <div
          v-if="loading"
          class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
        >
          正在读取…
        </div>
        <div
          v-else-if="!statusTotal"
          class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
        >
          台账里还没有员工档案，占比先空着。
        </div>
        <div
          v-else
          class="px-[18px] py-4"
        >
          <div class="flex h-2.5 overflow-hidden rounded-[4px] bg-panel-2">
            <span
              v-for="s in PERSONNEL_STATS.statusDistribution"
              :key="s.workStatus"
              class="h-full"
              :class="statusBarClass(s.workStatus)"
              :style="{ width: `${statusShare(s.count)}%` }"
              :title="`${s.workStatusText}：${intFmt(s.count)} 人`"
            />
          </div>
          <div class="mt-4 flex flex-wrap gap-x-[18px] gap-y-2.5">
            <span
              v-for="s in PERSONNEL_STATS.statusDistribution"
              :key="s.workStatus"
              class="flex items-center gap-[7px] text-[12.5px] text-ink-3"
            >
              <i
                class="h-2.5 w-2.5 rounded-[3px]"
                :class="statusBarClass(s.workStatus)"
              />
              {{ s.workStatusText }}
              <b class="num font-semibold text-ink-2">{{ intFmt(s.count) }}</b>
              <span>{{ statusShare(s.count) }}%</span>
            </span>
          </div>
          <div class="mt-4 border-t border-line pt-3 text-[12.5px] text-ink-3">
            人员合计 <b class="num font-semibold text-ink">{{ intFmt(statusTotal) }}</b> 人
          </div>
        </div>
      </div>
    </div>

    <!-- 近 6 月入职/离职趋势 -->
    <div class="card">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-line px-[18px] pb-3 pt-4">
        <div class="flex items-center gap-2">
          <TrendingUp class="h-4 w-4 text-up" />
          <span class="text-[15px] font-bold">近 6 个月入职 / 离职趋势</span>
        </div>
        <div class="flex flex-wrap gap-x-[14px] gap-y-2">
          <span class="flex items-center gap-[6px] text-[12px] text-ink-3">
            <i class="h-2 w-2 rounded-[3px] bg-up" />入职
          </span>
          <span class="flex items-center gap-[6px] text-[12px] text-ink-3">
            <i class="h-2 w-2 rounded-[3px] bg-down" />离职
          </span>
        </div>
      </div>
      <div
        v-if="loading"
        class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
      >
        正在读取…
      </div>
      <div
        v-else-if="!PERSONNEL_STATS.hireLeaveTrend.length"
        class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
      >
        还没有趋势数据。
      </div>
      <div
        v-else
        class="px-[18px] pb-4 pt-5"
      >
        <div class="flex h-[200px] items-end gap-6">
          <div
            v-for="p in PERSONNEL_STATS.hireLeaveTrend"
            :key="p.month"
            class="flex h-full flex-1 flex-col justify-end"
          >
            <div class="flex h-full items-end justify-center gap-[6px]">
              <div
                class="w-[22px] rounded-t-[4px] bg-up transition-[height]"
                :style="{ height: barHeight(p.hireCount) }"
                :title="`${p.month} 入职：${intFmt(p.hireCount)} 人`"
              />
              <div
                class="w-[22px] rounded-t-[4px] bg-down transition-[height]"
                :style="{ height: barHeight(p.leaveCount) }"
                :title="`${p.month} 离职：${intFmt(p.leaveCount)} 人`"
              />
            </div>
            <div class="mt-2 text-center text-[12px] text-ink-3">
              {{ monthLabel(p.month) }}
            </div>
          </div>
        </div>
        <div class="mt-4 flex items-center justify-between border-t border-line pt-3 text-[12.5px] text-ink-3">
          <span class="flex items-center gap-1.5">
            <TrendingUp class="h-3.5 w-3.5 text-up" />六个月入职合计
            <b class="num font-semibold text-ink-2">{{ intFmt(PERSONNEL_STATS.hireLeaveTrend.reduce((n, p) => n + p.hireCount, 0)) }}</b> 人
          </span>
          <span class="flex items-center gap-1.5">
            <TrendingDown class="h-3.5 w-3.5 text-down" />六个月离职合计
            <b class="num font-semibold text-ink-2">{{ intFmt(PERSONNEL_STATS.hireLeaveTrend.reduce((n, p) => n + p.leaveCount, 0)) }}</b> 人
          </span>
        </div>
      </div>
    </div>
  </div>
</template>
