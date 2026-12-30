<script setup lang="ts">
// 展开区单行迷你矩阵 (刀A-2; 定案 8「点行同页展开, 无弹窗」): 该人该任务的日期格横排,
// 直用 OaEditableCell (格级即时保存, 回车/Tab 跳格由格组件自己管; 已点结月锁灰)。
// 考勤对照行 = 对账端点按月懒取 (出勤 vs 填报, 月报未落档显式警示); 首报/代改痕迹点 ▲ 懒加载。
import { computed, onMounted, shallowRef } from 'vue'
import OaEditableCell from '@/components/OaEditableCell.vue'
import type { OaCellHistoryItem } from '@/components/OaEditableCell.vue'
import { fetchBaseDailyLogs, fetchBaseSettleRecon, type BaseFillDayCell } from '@/data/base'
import { attendDiffText, cellMapOf, cellDisplayQty, cellSaveQty, dailyLogText, matrixDays } from '@/biz/baseFill'

const props = defineProps<{
  taskId: string
  empId: string
  /** 区间内该人该任务的日格 (服务端只回有量的日子; 矩阵列按区间逐日铺) */
  dailies: BaseFillDayCell[]
  from: string
  to: string
  /** 格级保存 (页面实现: /task/daily 传 empId 代改 + 成功后回灌重拉) */
  save: (date: string, qty: number) => Promise<void>
}>()

const days = computed(() => matrixDays(props.from, props.to))
const cells = computed(() => cellMapOf(props.dailies))

function cellAt(date: string): BaseFillDayCell | undefined {
  return cells.value.get(date)
}

function saver(date: string): (v: string | number) => Promise<void> {
  return (v) => props.save(date, cellSaveQty(v))
}

/** ▲历史懒加载 (只配在有报量的格上; 空格无痕可查) */
async function historyOf(date: string): Promise<OaCellHistoryItem[]> {
  const rows = await fetchBaseDailyLogs(props.taskId, props.empId, date)
  return rows.map((r) => ({ time: r.createdAt, text: dailyLogText(r) }))
}

// ──── 考勤对照行 (出勤 N 天/填报 N 天; 数据 = settle-recon 同款月度对账, 月报未落档显式警示;
//      按区间首月取 —— 考勤月报口径是「人×月」, 跨月区间时各月对照在点结核对弹窗里看) ────
const attText = shallowRef('')

onMounted(() => {
  const ym = props.from.slice(0, 7)
  if (!/^\d{4}-\d{2}$/.test(ym)) return
  void fetchBaseSettleRecon(props.taskId, ym)
    .then((shell) => {
      const row = shell.rows.find((r) => r.empId === props.empId)
      if (row) attText.value = attendDiffText(row.attendDays, row.filledDays)
    })
    .catch(() => { attText.value = '' }) // 对照取不到不打断矩阵 (锁态与格保存不受影响)
})
</script>

<template>
  <div class="px-1 pb-2.5 pt-1">
    <div class="oa-scroll overflow-x-auto">
      <div class="flex min-w-max gap-[3px]">
        <div
          v-for="d in days"
          :key="d"
          class="w-[44px] shrink-0 text-center"
        >
          <div class="text-[11px] text-ink-3">
            {{ Number(d.slice(8, 10)) }}
          </div>
          <OaEditableCell
            :value="cellDisplayQty(cellAt(d))"
            type="number"
            :locked="cellAt(d)?.locked ?? false"
            :history-loader="cellAt(d) ? () => historyOf(d) : undefined"
            :on-save="saver(d)"
          />
        </div>
      </div>
    </div>
    <div
      v-if="attText"
      class="mt-1.5 text-[12px] text-ink-3"
    >
      考勤对照:{{ attText }}
    </div>
  </div>
</template>
