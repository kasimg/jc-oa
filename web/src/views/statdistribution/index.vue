<script setup lang="ts">
// 人员构成 /statdistribution — 统计分析五子页之二
// 三张结构清单同源 data/personnelStatistics:
//   人员状态结构 (五档含未填写/已离职, 不含放弃入职, 分母 = 人员合计)、
//   在职用工性质结构 (分母 = 在职合计)、部门在职人数分布 (分母 = 各部门在职之和)。
// 口径差异在页内标清: 状态表是五档全体人员, 性质/部门表只有在职 (试用/正式/待离职)。
import { computed, ref } from 'vue'
import { PieChart } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  PERSONNEL_STATISTICS, ensureStatisticsBoot, personTotal, resetStatisticsBoot, share,
} from '@/data/personnelStatistics'
import { statusBarClass } from '@/data/personnelRoster'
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
const persons = computed(() => personTotal(PERSONNEL_STATISTICS.statusCounts))

/** 状态色档 (纯展示; 文案吃后端 workStatusText): 单源 data/personnelRoster statusBarClass (刀3批5 顺修, 4 档按徽标口径灰) */
const statusMax = computed(() => Math.max(1, ...dashboard.value.statusDistribution.map((s) => s.count)))

const workTypeTotal = computed(() => dashboard.value.workTypeDistribution.reduce((n, w) => n + w.count, 0))
const workTypeMax = computed(() => Math.max(1, ...dashboard.value.workTypeDistribution.map((w) => w.count)))

const deptTotal = computed(() => dashboard.value.deptDistribution.reduce((n, d) => n + d.count, 0))
const deptMax = computed(() => Math.max(1, ...dashboard.value.deptDistribution.map((d) => d.count)))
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
        <!-- 人员状态结构 -->
        <div class="card">
          <div class="flex items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
            <PieChart class="h-4 w-4 text-accent" />
            <span class="text-[15px] font-bold">人员状态结构</span>
          </div>
          <div
            v-if="!dashboard.statusDistribution.length"
            class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
          >
            台账里还没有员工档案。
          </div>
          <div
            v-else
            class="px-[18px] py-4"
          >
            <div class="flex h-2.5 overflow-hidden rounded-[4px] bg-panel-2">
              <span
                v-for="s in dashboard.statusDistribution"
                :key="s.workStatus"
                class="h-full"
                :class="statusBarClass(s.workStatus)"
                :style="{ width: `${share(s.count, persons)}%` }"
                :title="`${s.workStatusText}：${intFmt(s.count)} 人`"
              />
            </div>
            <div class="mt-4 space-y-2.5">
              <div
                v-for="s in dashboard.statusDistribution"
                :key="s.workStatus"
                class="flex items-center gap-3"
              >
                <span class="flex w-[72px] shrink-0 items-center gap-[7px] text-[12.5px] text-ink-2">
                  <i
                    class="h-2.5 w-2.5 rounded-[3px]"
                    :class="statusBarClass(s.workStatus)"
                  />{{ s.workStatusText }}
                </span>
                <span class="h-2 flex-1 overflow-hidden rounded-[3px] bg-panel-2">
                  <span
                    class="block h-full rounded-[3px]"
                    :class="statusBarClass(s.workStatus)"
                    :style="{ width: `${Math.round((s.count / statusMax) * 100)}%` }"
                  />
                </span>
                <span class="num w-16 shrink-0 text-right text-[13px] font-semibold">
                  {{ intFmt(s.count) }} <span class="text-[11px] font-normal text-ink-3">{{ share(s.count, persons) }}%</span>
                </span>
              </div>
            </div>
          </div>
        </div>

        <!-- 用工性质结构 -->
        <div class="card">
          <div class="flex items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
            <PieChart class="h-4 w-4 text-accent" />
            <span class="text-[15px] font-bold">在职用工性质结构</span>
          </div>
          <div
            v-if="!workTypeTotal"
            class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
          >
            还没有在职员工。
          </div>
          <div
            v-else
            class="space-y-2.5 px-[18px] py-4"
          >
            <div
              v-for="w in dashboard.workTypeDistribution"
              :key="w.workType"
              class="flex items-center gap-3"
            >
              <span class="w-[72px] shrink-0 text-[12.5px] text-ink-2">{{ w.workTypeText }}</span>
              <span class="h-2 flex-1 overflow-hidden rounded-[3px] bg-panel-2">
                <span
                  class="block h-full rounded-[3px] bg-info"
                  :style="{ width: `${Math.round((w.count / workTypeMax) * 100)}%` }"
                />
              </span>
              <span class="num w-16 shrink-0 text-right text-[13px] font-semibold">
                {{ intFmt(w.count) }} <span class="text-[11px] font-normal text-ink-3">{{ share(w.count, workTypeTotal) }}%</span>
              </span>
            </div>
          </div>
        </div>
      </div>

      <!-- 部门分布 -->
      <div class="card">
        <div class="flex flex-wrap items-center gap-2 border-b border-line px-[18px] pb-3 pt-4">
          <PieChart class="h-4 w-4 text-accent" />
          <span class="text-[15px] font-bold">部门在职人数分布</span>
        </div>
        <div
          v-if="!dashboard.deptDistribution.length"
          class="px-[18px] py-10 text-center text-[12.5px] text-ink-3"
        >
          部门维度还没有在职记录。
        </div>
        <div
          v-else
          class="space-y-2.5 px-[18px] py-4"
        >
          <div
            v-for="d in dashboard.deptDistribution"
            :key="d.departmentId || 'none'"
            class="flex items-center gap-3"
          >
            <span
              class="w-[140px] shrink-0 truncate text-[12.5px] text-ink-2"
              :title="d.departmentName"
            >
              {{ d.departmentName || '未挂部门' }}
            </span>
            <span class="h-2 flex-1 overflow-hidden rounded-[3px] bg-panel-2">
              <span
                class="block h-full rounded-[3px] bg-accent"
                :style="{ width: `${Math.round((d.count / deptMax) * 100)}%` }"
              />
            </span>
            <span class="num w-16 shrink-0 text-right text-[13px] font-semibold">
              {{ intFmt(d.count) }} <span class="text-[11px] font-normal text-ink-3">{{ share(d.count, deptTotal) }}%</span>
            </span>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>
