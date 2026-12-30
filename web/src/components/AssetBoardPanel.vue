<script setup lang="ts">
// 资产看板 Panel (批次8 AB7) — /assetboard 独立页与 /assets 台账「看板」页签两处挂载,
// 数据同一支 assetboard.ts 口径函数 (三条铁律见该文件头, 图表复用 /board 的房内组件零新依赖)。
// 卡片可点只 emit jump(key): 落地行为归宿主 —— 台账页签就地换页签+挂同支筛选, 独立页跨页 ?jump=。
// 样式统一 刀3: 三组手写统计 button → KpiStrip (jump 语义原样: @pick 里 emit jump, 面板内跳签归父页);
// 图表区手写卡 → ChartCard, 行编排归 PaneRow。
import { computed } from 'vue'
import BarList from '@/components/BarList.vue'
import ChartCard from '@/components/ChartCard.vue'
import DonutChart from '@/components/DonutChart.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import PaneRow from '@/components/PaneRow.vue'
import {
  boardByCat, boardByDept, boardByState, boardCounts, boardTodos, boardWarns,
  type BoardCardKey,
} from '@/data/assetboard'
import { ASSET_ITEMS, ASSET_LOGS, ASSET_REPAIRS, ASSET_WARN } from '@/data/assets'
import { todayText } from '@/utils/format'

const emit = defineEmits<{ jump: [key: BoardCardKey] }>()

const counts = computed(() => boardCounts(ASSET_ITEMS, ASSET_LOGS, todayText()))
const todos = computed(() => boardTodos(ASSET_REPAIRS, ASSET_ITEMS, ASSET_LOGS, todayText()))
const warns = computed(() => boardWarns(ASSET_ITEMS, ASSET_LOGS, ASSET_WARN, todayText()))
const catRows = computed(() => boardByCat(ASSET_ITEMS))
const deptRows = computed(() => boardByDept(ASSET_ITEMS))
const stateRows = computed(() => boardByState(ASSET_ITEMS))

/** 跳签目标与 KpiStrip 的 jump 契约同形: 目标签 = 卡片 key (父页 BOARD_JUMP 折转), 不写筛选补丁 */
const jumpOf = (k: BoardCardKey): { pane: string } => ({ pane: k })

/** 五数四格 (终态与易耗品只作脚注, 不进本带) */
const fiveItems = computed<KpiStripItem[]>(() => [
  { label: '在册固定资产', value: counts.value.total, jump: jumpOf('total') },
  { label: '购买取得', value: counts.value.fixed, jump: jumpOf('fixed') },
  { label: '已使用', value: counts.value.inUse, jump: jumpOf('inUse') },
  { label: '闲置', value: counts.value.idle, jump: jumpOf('idle') },
])
/** 待办两格 */
const todoItems = computed<KpiStripItem[]>(() => [
  { label: '待维修', value: todos.value.repair, tone: 'warn', jump: jumpOf('repair') },
  { label: '待归还', value: todos.value.returning, tone: 'warn', jump: jumpOf('returning') },
])
/** 预警四格 (共用 30 天窗; overdue = 其中已过期件数, 有则红档 + 并列副值) */
const warnItems = computed<KpiStripItem[]>(() => warns.value.map((w) => ({
  label: w.label,
  value: w.n,
  subs: w.overdue ? [`已过期 ${w.overdue}`] : [],
  tone: w.overdue ? 'down' : 'warn',
  tip: w.overdue
    ? `${w.label} ${w.n} 件（30 天窗内，已过期 ${w.overdue} 件）`
    : `${w.label} ${w.n} 件（30 天窗内）`,
  jump: jumpOf(w.key),
})))

/** KpiStrip 回抛的下钻目标 = 卡片 key (与旧手写 button 的 emit('jump', key) 同一语义) */
function onPick(t: { pane: string }): void {
  emit('jump', t.pane as BoardCardKey)
}
</script>

<template>
  <div class="mt-5 space-y-4">
    <!-- 五数一条带 / 待办一条带 / 预警一条带 (KpiStrip 独占一行等分, 行序与原三组统计卡一致) -->
    <KpiStrip
      :items="fiveItems"
      @pick="onPick"
    />
    <KpiStrip
      :items="todoItems"
      @pick="onPick"
    />
    <KpiStrip
      :items="warnItems"
      @pick="onPick"
    />

    <!-- 按类别 / 按区域条形 (主次 split) -->
    <PaneRow template="split">
      <ChartCard title="按类别">
        <BarList
          :rows="catRows"
          empty="台账里还没有在册资产"
        />
      </ChartCard>
      <ChartCard title="按区域">
        <BarList
          :rows="deptRows"
          empty="还没有资产填过使用区域"
        />
      </ChartCard>
    </PaneRow>

    <!-- 状态分布环图 (唯独它数终态) -->
    <PaneRow template="full">
      <ChartCard title="状态分布">
        <DonutChart
          :rows="stateRows"
          unit="件资产"
          empty="台账还是空的"
        />
      </ChartCard>
    </PaneRow>
  </div>
</template>
