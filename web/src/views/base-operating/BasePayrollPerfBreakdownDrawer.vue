<script setup lang="ts">
// 基地薪酬·单人项目绩效计算依据与考勤核对抽屉 (V465 ticket 08):
// 展示出勤统计、执行计价明细、逐日原始产量、月汇总、量结状态/版本、规则参数与红字异常提示。
import Drawer from '@/components/Drawer.vue'
import OaTable, { type OaCol } from '@/components/OaTable.vue'
import type {
  BasePerfDailyRow,
  BasePerfDetailBreakdown,
  BasePerfEmpSnapshot,
  BasePerfTaskSnapshot,
} from '@/data/baseOperatingPayrollPerf'
import { money } from '@/utils/format'
import { AlertTriangle, Lock } from 'lucide-vue-next'

const open = defineModel<boolean>('open', { default: false })

const props = defineProps<{
  employee: BasePerfEmpSnapshot | null
  snapshotStatus: string
  snapshotStatusText: string
  sealVersion: number
  calculatedAt: string
  sealedAt: string
  tasks: BasePerfTaskSnapshot[]
}>()

function tasksForDetail(pricingDetailId: string): BasePerfTaskSnapshot[] {
  return props.tasks.filter((t) => t.pricingDetailId === pricingDetailId && t.settleStatus === 'ACTIVE')
}

function dailyCols(detail: BasePerfDetailBreakdown): OaCol<BasePerfDailyRow>[] {
  const cols: OaCol<BasePerfDailyRow>[] = [
    { key: 'reportDate', title: '日期', width: 'w-[110px]', text: (r) => r.reportDate },
    {
      key: 'taskItems',
      title: '各任务已结原始量',
      text: (r) => r.taskItems.map((it) => `${it.taskTitle}(v${String(it.versionNo ?? 0)}): ${String(it.qty)}`).join('；'),
    },
    { key: 'mergedQty', title: '日合并量', num: true, text: (r) => String(r.mergedQty) },
  ]
  if (detail.cycleType === 'DAILY') {
    cols.push({
      key: 'dailyPerf',
      title: '日算绩（高精度）',
      num: true,
      text: (r) => (r.dailyPerf != null ? String(r.dailyPerf) : '—'),
    })
  }
  return cols
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="lg"
    :title="`绩效核对与计算依据 · ${employee?.employeeName ?? ''}`"
    :dirty="false"
    :busy="false"
  >
    <div
      v-if="!employee"
      class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      暂无该员工的项目绩效核对快照
    </div>

    <div
      v-else
      class="space-y-4"
    >
      <div class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-line bg-surface-2/40 px-3.5 py-2.5 text-[12px]">
        <div class="flex flex-wrap items-center gap-2">
          <span
            class="inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 font-medium"
            :class="snapshotStatus === 'SEALED'
              ? 'bg-emerald-50 text-emerald-700'
              : 'bg-sky-50 text-sky-700'"
          >
            <Lock
              v-if="snapshotStatus === 'SEALED'"
              class="h-3 w-3"
            />
            {{ snapshotStatusText }}
            <template v-if="sealVersion > 0">
              · v{{ sealVersion }}
            </template>
          </span>
          <span class="text-ink-3">算薪时刻：{{ calculatedAt || '—' }}</span>
          <span
            v-if="sealedAt"
            class="text-ink-3"
          >封账时刻：{{ sealedAt }}</span>
        </div>
        <div class="font-semibold tabular-nums text-ink">
          项目绩效合计：<span class="text-accent">{{ money(employee.perfAmount) }}</span> 元
        </div>
      </div>

      <!-- 出勤统计并排核对 -->
      <div class="rounded-[10px] border border-line bg-panel p-3.5">
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          考勤月报统计（{{ employee.attStats.confirmStatus === 1 ? '已确认' : '待确认' }}）
        </div>
        <div class="grid grid-cols-3 gap-2 text-[12px] sm:grid-cols-6">
          <div>
            <div class="text-ink-3">
              实出勤天数
            </div>
            <div class="font-semibold tabular-nums text-ink">
              {{ employee.attStats.attendDays }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              应出勤天数
            </div>
            <div class="font-semibold tabular-nums text-ink">
              {{ employee.attStats.shouldDays }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              迟到 / 早退
            </div>
            <div class="font-semibold tabular-nums text-ink">
              {{ employee.attStats.lateCount }} / {{ employee.attStats.earlyCount }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              缺卡次数
            </div>
            <div class="font-semibold tabular-nums text-ink">
              {{ employee.attStats.missCardCount }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              旷工天数
            </div>
            <div class="font-semibold tabular-nums text-ink">
              {{ employee.attStats.absentDays }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              请假天数
            </div>
            <div class="font-semibold tabular-nums text-ink">
              {{ employee.attStats.leaveDays }}
            </div>
          </div>
        </div>
      </div>

      <!-- 缺规则 / 未量结标红警告 -->
      <div
        v-if="employee.zeroReasons.length"
        class="rounded-[10px] border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-[12px] text-rose-800"
      >
        <div class="flex items-center gap-1.5 font-semibold">
          <AlertTriangle class="h-4 w-4 text-rose-600" />
          存在按 0 计或未量结提示（不阻断整组算薪）
        </div>
        <ul class="mt-1 list-disc space-y-0.5 pl-5 text-[11.5px]">
          <li
            v-for="(z, idx) in employee.zeroReasons"
            :key="idx"
          >
            {{ z.message }}
          </li>
        </ul>
      </div>

      <!-- 按执行计价明细逐项展开 -->
      <div
        v-if="!employee.details.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        本月无参与计绩效任务的产量记录
      </div>

      <div
        v-for="detail in employee.details"
        :key="detail.pricingDetailId"
        class="space-y-2.5 rounded-[10px] border border-line bg-panel p-3.5"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div>
            <div class="text-[13px] font-semibold text-ink">
              {{ detail.projectName }}（{{ detail.projectCode }}）· {{ detail.stage ? `${detail.stage} / ` : '' }}{{ detail.dataType }}（{{ detail.unit }}）
            </div>
            <div
              v-if="detail.ruleId"
              class="mt-0.5 text-[11.5px] text-ink-3"
            >
              规则 v{{ detail.ruleVersion }}：{{ detail.cycleType === 'DAILY' ? '按日' : '按月' }} ·
              保底 {{ detail.floorQty }} · 基础 {{ money(detail.basePerf ?? 0) }} · 超额单价 {{ detail.overUnitPrice }}
            </div>
            <div
              v-else
              class="mt-0.5 text-[11.5px] font-medium text-rose-600"
            >
              未配置绩效规则，本明细暂按 0 计
            </div>
          </div>

          <div class="text-right">
            <div class="text-[11.5px] text-ink-3">
              已量结月汇总：{{ detail.settledMonthlyQty }} {{ detail.unit }}
            </div>
            <div class="text-[13.5px] font-semibold tabular-nums text-accent">
              {{ money(detail.perfAmount) }} 元
            </div>
          </div>
        </div>

        <!-- 量结状态标签 -->
        <div class="flex flex-wrap gap-1.5 text-[11.5px]">
          <span
            v-for="t in tasksForDetail(detail.pricingDetailId)"
            :key="t.taskId"
            class="rounded bg-emerald-50 px-2 py-0.5 text-emerald-700"
          >
            {{ t.title }} · 已量结 v{{ t.versionNo }}
          </span>
          <span
            v-for="u in detail.unsettledTasks"
            :key="u.taskId"
            class="rounded bg-rose-50 px-2 py-0.5 font-medium text-rose-700"
          >
            {{ u.taskTitle }} · 有量({{ u.qty }})未量结（按 0 计）
          </span>
        </div>

        <!-- 逐日产量与每日明细 -->
        <OaTable
          v-if="detail.dailyRows.length"
          :cap="false"
          :page="1"
          :page-size="50"
          :cols="dailyCols(detail)"
          :rows="detail.dailyRows"
          :row-key="(d: BasePerfDailyRow) => d.reportDate"
          empty-text="暂无逐日产量记录"
        />
      </div>

      <!-- 薪资三合计 -->
      <div class="grid grid-cols-3 gap-3 rounded-[10px] border border-line bg-surface-2/40 p-3 text-[12px]">
        <div>
          <div class="text-ink-3">
            应发工资
          </div>
          <div class="mt-0.5 font-semibold tabular-nums text-ink">
            {{ money(employee.grossAmount) }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            个人所得税
          </div>
          <div class="mt-0.5 font-semibold tabular-nums text-ink">
            {{ money(employee.taxAmount) }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            实发工资
          </div>
          <div class="mt-0.5 font-semibold tabular-nums text-accent">
            {{ money(employee.netAmount) }}
          </div>
        </div>
      </div>
    </div>
  </Drawer>
</template>
