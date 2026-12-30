<script setup lang="ts">
// 客户结算记录信息与更正面板 (工单 03): 置底默认折叠为单行摘要条 (创建人/时间/更正条数/「调整归属月」入口),
// 点击展开完整更正历史及迁月表单 (只迁至未录入月, 保留原实际期间与发票关系; 冲突/版本原句上屏).
import { computed, shallowRef, watch } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import { currentMonth, moveMonthInputError } from '@/biz/settleCustomer'
import { timelineValueText } from '@/biz/bizTimeline'
import { moveSettleCustomerMonth, type SettleCustomerPeriod } from '@/data/settleCustomer'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  project: string
  period: SettleCustomerPeriod
  recordId: string
  month: string
  version: number
  moveDisabled?: boolean
}>()
const emit = defineEmits<{ moved: [] }>()
const monthMax = currentMonth()
const expanded = shallowRef(false)
const moveOpen = shallowRef(false)
const moveMonth = shallowRef('')
const moveReason = shallowRef('')
const moveErr = shallowRef('')
const moveBusy = shallowRef(false)
const history = computed(() => props.period.history ?? [])

watch(() => props.recordId, () => {
  expanded.value = false
  moveOpen.value = false
  moveErr.value = ''
})

function toggleMove(): void {
  if (props.moveDisabled) return
  const next = !moveOpen.value
  moveOpen.value = next
  if (next) expanded.value = true
  moveErr.value = ''
}

async function confirmMove(): Promise<void> {
  if (moveBusy.value || props.moveDisabled) return
  const err = moveMonthInputError({
    fromMonth: props.month, month: moveMonth.value, reason: moveReason.value,
  })
  if (err) {
    moveErr.value = err
    return
  }
  moveErr.value = ''
  moveBusy.value = true
  const ok = await submitWithToast(async () => {
    try {
      await moveSettleCustomerMonth({
        project: props.project,
        recordId: props.recordId,
        month: moveMonth.value.trim(),
        reason: moveReason.value.trim(),
        version: props.version,
      })
    } catch (e) {
      moveErr.value = e instanceof Error ? e.message : String(e)
      throw e
    }
  }, '归属月已调整')
  moveBusy.value = false
  if (ok) emit('moved')
}
</script>

<template>
  <SettleModalCard
    v-model:expanded="expanded"
    tone="plain"
    collapsible
    expand-label="展开历史"
    collapse-label="收起"
    :force-body="moveOpen || !!moveErr"
    header-class="flex-wrap gap-y-1.5"
    body-class="space-y-3 px-3.5 py-2.5 text-[12.5px]"
  >
    <template #header>
      <span class="font-semibold text-ink">记录与更正信息</span>
      <span class="text-ink-2">创建人：<b class="text-ink">{{ period.createdByName || '—' }}</b></span>
      <span class="text-ink-2">创建时间：<b class="text-ink">{{ period.createdAt || '—' }}</b></span>
      <span class="rounded-full bg-panel-2 px-2 py-0.5 text-[11px] font-medium text-ink-2">更正记录 {{ history.length }} 条</span>
      <span
        v-if="moveDisabled"
        class="text-[11.5px] text-warn"
      >当前有未保存改动，暂不能调整归属月</span>
      <button
        type="button"
        class="btn xs shrink-0 print:hidden"
        :disabled="moveBusy || moveDisabled"
        @click.stop="toggleMove"
      >
        调整归属月
      </button>
    </template>

    <div
      v-if="moveOpen"
      class="flex flex-wrap items-end gap-2 rounded-[8px] border border-line bg-page/70 p-2.5"
    >
      <label class="flex flex-col gap-1">
        <span class="font-semibold text-ink-2">目标归属月</span>
        <OaDateField
          v-model="moveMonth"
          kind="month"
          :max="monthMax"
          aria-label="目标归属月"
          class="inp h-9 iw-m"
        />
      </label>
      <label class="flex flex-col gap-1">
        <span class="font-semibold text-ink-2">迁月原因</span>
        <input
          v-model="moveReason"
          class="inp h-9 text-[12.5px]"
          maxlength="200"
          placeholder="调整归属月必须填写原因"
          aria-label="迁月原因"
        >
      </label>
      <button
        type="button"
        class="btn xs primary"
        :disabled="moveBusy || moveDisabled"
        @click="confirmMove"
      >
        {{ moveBusy ? '迁月中…' : '确认迁月' }}
      </button>
      <span class="text-[11.5px] text-ink-3">仅迁至未录入月，保留原实际期间与发票关系</span>
      <div
        v-if="moveErr"
        class="basis-full text-[12px] font-semibold text-down"
      >
        {{ moveErr }}
      </div>
    </div>

    <div class="space-y-1.5">
      <div class="font-semibold text-ink-2">
        更正历史
      </div>
      <div
        v-if="!history.length"
        class="text-[12px] text-ink-3"
      >
        暂无更正记录
      </div>
      <div
        v-for="h in history"
        :key="h.id"
        class="oa-correction-history rounded-[8px] border border-line px-2.5 py-1.5 text-[12px] text-ink-2"
      >
        <div class="flex flex-wrap items-center gap-x-2">
          <span class="badge">{{ h.actionText || h.action || '更正' }}</span>
          <span>{{ h.actorName || '—' }}</span>
          <span class="text-ink-3">{{ h.operatedAt || h.occurredOn || '—' }}</span>
          <span>原因：{{ h.reason || '—' }}</span>
        </div>
        <div
          v-for="(c, i) in h.changes"
          :key="`${h.id}-${c.field}-${i}`"
          class="mt-0.5 text-ink-3"
        >
          {{ c.label || c.field || '字段' }}：{{ timelineValueText(c.before) }} → {{ timelineValueText(c.after) }}
        </div>
      </div>
    </div>
  </SettleModalCard>
</template>
