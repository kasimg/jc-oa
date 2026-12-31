<script setup lang="ts">
// 需求管理「统计」签 (切片5): 月份 + (manage 点持有者) 受理人筛选 + 月度概况 KPI 带
// + 四维均分/综合分 + 分类分布 (纯 CSS 条形, 不新增图表库, 照人事仪表盘先例) + 明细导出。
// 数据只吃 GET /api/demand/stats (读键 demandStats; 口径/空分母文案全在服务端 §3.2),
// 导出 POST /api/demand/export (manage 点才出按钮, 真闸在服务端); 切换月/受理人即重拉,
// 失败挂 DataLoadBanner 显式警示 (D2), rows=null 保持现值不清空。
import { computed, onMounted, shallowRef, watch } from 'vue'
import { Download, RefreshCw } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { useFilterRail, type FilterRailConfig, type FilterRailSharedFilter } from '@/components/filterRailBridge'
import { DEMAND_STATS, exportDemands, loadDemandStats } from '@/data/demand'
import { PERSON_ACCOUNTS, loadPersonCandidates } from '@/data/personSource'
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { monthText } from '@/utils/format'
import { PT } from '@/permPoints'

const auth = useAuthStore()
/** 管理点 = 全员/按受理人统计与导出入口 (非持有者只看我的统计, 真闸在服务端) */
const canManage = computed(() => auth.hasPoint(PT['demand.manage']))

const month = shallowRef(monthText())
const handlerId = shallowRef('')
const busy = shallowRef(false)

const handlerOpts = computed(() => PERSON_ACCOUNTS.map((p) => ({ v: p.userId, t: p.nickname || p.empName })))

async function reload(): Promise<void> {
  busy.value = true
  // 不拦并发: 月/受理人连改时以 data 层 reqSeq 为准 (晚到旧响应丢弃), 末次条件必落表
  await loadDemandStats(month.value, canManage.value ? handlerId.value : '')
  busy.value = false
}

onMounted(() => {
  // 受理人候选打开即拉 (D4②: 别页会写、本签要吃; 失败静默留旧名单)
  if (canManage.value) void loadPersonCandidates().catch(() => {})
  void reload()
})
watch([month, handlerId], () => void reload())

function ratingText(value: number | null): string {
  return value === null ? '—' : value.toFixed(1)
}

const mainKpis = computed<KpiStripItem[]>(() => [
  { label: '本月新增', value: DEMAND_STATS.newCount, unit: '单', tone: 'accent' },
  { label: '完成数', value: DEMAND_STATS.doneCount, unit: '单', tone: 'up' },
  { label: '平均处理时长', value: DEMAND_STATS.avgHandleText || '—' },
  { label: '平均生命周期', value: DEMAND_STATS.avgLifecycleText || '—' },
  {
    label: '按时率',
    value: DEMAND_STATS.onTimeText || '—',
    subs: DEMAND_STATS.onTimeBase > 0 ? [`${DEMAND_STATS.onTimeCount}/${DEMAND_STATS.onTimeBase}`] : [],
  },
  { label: '加权分', value: DEMAND_STATS.workloadScore },
])

const ratingKpis = computed<KpiStripItem[]>(() => [
  { label: '响应速度', value: ratingText(DEMAND_STATS.ratingSpeed) },
  { label: '专业质量', value: ratingText(DEMAND_STATS.ratingProfessional) },
  { label: '沟通配合', value: ratingText(DEMAND_STATS.ratingCommunication) },
  { label: '整体满意度', value: ratingText(DEMAND_STATS.ratingOverall) },
  { label: '综合分', value: ratingText(DEMAND_STATS.ratingAvg), tone: 'accent' },
])

const catMax = computed(() => Math.max(1, ...DEMAND_STATS.categories.map((c) => c.count)))
function catWidth(count: number): string {
  return `${Math.max(4, Math.round((count / catMax.value) * 100))}%`
}

async function onExport(): Promise<void> {
  await submitWithToast(() => exportDemands(month.value), '需求明细已导出')
}

useFilterRail(computed<FilterRailConfig>(() => {
  const sharedFilters: FilterRailSharedFilter[] = [
    {
      key: 'month',
      label: '统计月份',
      kind: 'month',
      value: month.value,
      placeholder: '选择月份',
      onUpdate: (v) => { if (v) month.value = v },
    },
  ]
  if (canManage.value) {
    sharedFilters.push({
      key: 'handler',
      label: '受理人',
      kind: 'select',
      value: handlerId.value,
      clearable: true,
      placeholder: '全部',
      options: handlerOpts.value.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: (v) => { handlerId.value = v },
    })
  }
  return {
    sharedLabel: '筛选条件',
    sharedFilters,
  }
}))
</script>

<template>
  <div class="flex min-h-0 flex-col space-y-4">
    <DataLoadBanner
      tag="demandStats"
      :retry="reload"
    />

    <!-- 筛选已迁入左侧 FilterRail（工单 07），内容区仅保留只读范围说明与动作按钮 -->
    <div class="flex flex-wrap items-center gap-2">
      <span class="text-[12.5px] text-ink-3">{{ canManage ? '全员 / 按受理人统计' : '我的统计' }}</span>
      <button
        class="btn ghost ml-auto"
        :disabled="busy"
        @click="reload"
      >
        <RefreshCw class="mr-1 h-3.5 w-3.5" />刷新
      </button>
      <button
        v-if="canManage"
        class="btn"
        @click="onExport"
      >
        <Download class="mr-1 h-3.5 w-3.5" />导出明细
      </button>
    </div>

    <div class="card p-[18px]">
      <div class="mb-3 text-[13.5px] font-bold text-ink">
        月度概况
      </div>
      <KpiStrip
        plain
        :items="mainKpis"
      />
    </div>

    <div class="grid grid-cols-1 items-start gap-4 xl:grid-cols-2">
      <div class="card p-[18px]">
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          验收评分
        </div>
        <KpiStrip
          plain
          :items="ratingKpis"
        />
      </div>

      <div class="card p-[18px]">
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          分类分布
        </div>
        <div
          v-if="DEMAND_STATS.categories.length"
          class="space-y-2.5"
        >
          <div
            v-for="c in DEMAND_STATS.categories"
            :key="c.category"
          >
            <div class="flex items-center justify-between text-[12.5px]">
              <span class="text-ink-2">{{ c.category }}</span>
              <span class="num font-semibold text-ink">{{ c.count }}</span>
            </div>
            <div class="mt-1 h-1.5 rounded-full bg-line">
              <div
                class="h-full rounded-full bg-accent"
                :style="{ width: catWidth(c.count) }"
              />
            </div>
          </div>
        </div>
        <div
          v-else
          class="py-4 text-center text-[12.5px] text-ink-3"
        >
          本月还没有新增需求
        </div>
      </div>
    </div>
  </div>
</template>