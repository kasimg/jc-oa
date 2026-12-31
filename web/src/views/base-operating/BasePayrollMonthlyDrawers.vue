<script setup lang="ts">
// 基地薪酬·月度算薪反封账与明细抽屉 (从 BasePayrollMonthlyPanel 拆出以保持单文件 <= 800 行)。
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import BasePayrollPerfBreakdownDrawer from './BasePayrollPerfBreakdownDrawer.vue'
import type {
  BasePayrollMonthlyColumn,
  BasePayrollMonthlyDetail,
} from '@/data/baseOperatingPayroll'
import {
  BASE_PAYROLL_MONTHLY_STATS,
} from '@/data/baseOperatingPayroll'
import {
  BASE_PAYROLL_PERF_SNAPSHOT,
  type BasePerfEmpSnapshot,
} from '@/data/baseOperatingPayrollPerf'
import { money } from '@/utils/format'
import { Unlock } from 'lucide-vue-next'

const unsealOpen = defineModel<boolean>('unsealOpen', { required: true })
const detailOpen = defineModel<boolean>('detailOpen', { required: true })
const perfDrawerOpen = defineModel<boolean>('perfDrawerOpen', { required: true })

const props = defineProps<{
  busy: boolean
  unsealForm: { reason: string; notifyAck: boolean }
  detail: BasePayrollMonthlyDetail | null
  manualInputs: Record<string, number>
  selectedPerfEmployee: BasePerfEmpSnapshot | null
}>()

const { isDirty: unsealDirty } = useFormDirty(props.unsealForm, unsealOpen)
const { isDirty: detailDirty } = useFormDirty(props.manualInputs, detailOpen)

const emit = defineEmits<{
  'update:unsealReason': [v: string]
  'update:unsealNotifyAck': [v: boolean]
  'update:manualInput': [itemId: string, val: number]
  confirmUnseal: []
  saveColumn: [col: BasePayrollMonthlyColumn]
  openPerf: [employeeId: string]
}>()

function isPerfReadOnly(col: BasePayrollMonthlyColumn): boolean {
  return col.valueKind === 17
}
</script>

<template>
  <Drawer
    v-model:open="unsealOpen"
    size="sm"
    title="反封账解锁本月算薪"
    :dirty="unsealDirty"
    :busy="busy"
  >
    <div
      v-if="BASE_PAYROLL_MONTHLY_STATS.slipSent"
      class="rounded-[10px] border border-amber-300 bg-amber-50 p-3 text-[12.5px] text-amber-900"
    >
      <div class="font-semibold">
        当月该组已有发送给员工的电子工资条
      </div>
      <p class="mt-1 text-[12px] text-amber-800">
        反封账须填写原因并勾选「已在内部群通知员工」；反封账后系统将发送站内信通知相关员工，重算重封后可重发新版工资条。
      </p>
    </div>
    <OaModalCard tone="accent">
      <p class="text-[12px] text-ink-2">
        反封账后本期算薪将回退至「待计算」，须重新算薪并封账。若该组已有员工进入已确认发放的工资发放批则禁止反封账；若存在未发放批，须删除该批次后方可反封账。
      </p>
    </OaModalCard>
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField :label="`反封账原因${BASE_PAYROLL_MONTHLY_STATS.slipSent ? '（必填）' : '（选填）'}`">
          <OaTextarea
            :model-value="unsealForm.reason"
            maxlength="200"
            placeholder="请填写反封账原因，如：修正绩效规则或补录补贴"
            @update:model-value="emit('update:unsealReason', $event)"
          />
        </OaFormField>
        <label
          v-if="BASE_PAYROLL_MONTHLY_STATS.slipSent"
          class="flex cursor-pointer items-center gap-2 text-[12.5px] text-ink"
        >
          <input
            :checked="unsealForm.notifyAck"
            type="checkbox"
            class="h-4 w-4 rounded border-line accent-accent"
            @change="emit('update:unsealNotifyAck', ($event.target as HTMLInputElement).checked)"
          >
          <span>已在内部群通知员工</span>
        </label>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          type="button"
          class="btn"
          :disabled="busy"
          @click="unsealOpen = false"
        >
          取消
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="emit('confirmUnseal')"
        >
          <Unlock class="h-3.5 w-3.5" />{{ busy ? '处理中…' : '确认反封账' }}
        </button>
      </div>
    </template>
  </Drawer>

  <Drawer
    v-model:open="detailOpen"
    size="md"
    :title="`计薪单明细 · ${detail?.employeeName ?? ''}`"
    :dirty="detailDirty"
    :busy="busy"
  >
    <template v-if="detail">
      <OaModalCard tone="accent">
        <div class="grid grid-cols-3 gap-3 text-[12.5px]">
          <div>
            <div class="text-ink-3">
              应发工资
            </div>
            <div class="mt-0.5 text-[15px] font-semibold tabular-nums text-ink">
              {{ money(detail.grossAmount) }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              个人所得税
            </div>
            <div class="mt-0.5 text-[15px] font-semibold tabular-nums text-ink">
              {{ money(detail.taxAmount) }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              实发工资
            </div>
            <div class="mt-0.5 text-[15px] font-semibold tabular-nums text-accent">
              {{ money(detail.netAmount) }}
            </div>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard title="薪资明细项">
        <div class="divide-y divide-line">
          <div
            v-for="col in detail.columns"
            :key="col.itemId"
            class="py-3 first:pt-0 last:pb-0"
          >
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div>
                <div class="flex items-center gap-2 text-[13px] font-semibold text-ink">
                  <span>{{ col.itemName }}</span>
                  <span class="rounded bg-surface-2 px-1.5 py-0.5 text-[11px] font-normal text-ink-3">
                    {{ col.editable ? '手填项（重算保留）' : (isPerfReadOnly(col) ? '只读 · 基地项目绩效' : '只读自动计算') }}
                  </span>
                  <button
                    v-if="isPerfReadOnly(col) && detail"
                    type="button"
                    class="text-[11.5px] font-normal text-accent underline"
                    @click="emit('openPerf', detail.employeeId)"
                  >
                    查看绩效依据明细
                  </button>
                </div>
                <div
                  v-if="col.basis"
                  class="mt-1 text-[11.5px] text-ink-3"
                >
                  {{ col.basis }}
                </div>
                <div
                  v-if="col.warning"
                  class="mt-1 text-[11.5px] font-medium text-rose-600"
                >
                  警示：{{ col.warning }}
                </div>
              </div>

              <div
                v-if="col.editable && detail.status !== 3"
                class="flex items-center gap-2"
              >
                <input
                  :value="manualInputs[col.itemId]"
                  type="number"
                  step="0.01"
                  class="inp w-[124px] text-right tabular-nums"
                  @input="emit('update:manualInput', col.itemId, Number(($event.target as HTMLInputElement).value))"
                >
                <button
                  type="button"
                  class="btn sm primary"
                  :disabled="busy"
                  @click="emit('saveColumn', col)"
                >
                  保存
                </button>
              </div>
              <div
                v-else
                class="text-[13.5px] font-semibold tabular-nums text-ink"
              >
                {{ money(col.amount) }}
              </div>
            </div>
          </div>
        </div>
      </OaModalCard>
    </template>
  </Drawer>

  <BasePayrollPerfBreakdownDrawer
    v-model:open="perfDrawerOpen"
    :employee="selectedPerfEmployee"
    :snapshot-status="BASE_PAYROLL_PERF_SNAPSHOT.status"
    :snapshot-status-text="BASE_PAYROLL_PERF_SNAPSHOT.statusText"
    :seal-version="BASE_PAYROLL_PERF_SNAPSHOT.sealVersion"
    :calculated-at="BASE_PAYROLL_PERF_SNAPSHOT.calculatedAt"
    :sealed-at="BASE_PAYROLL_PERF_SNAPSHOT.sealedAt"
    :tasks="BASE_PAYROLL_PERF_SNAPSHOT.tasks"
  />
</template>
