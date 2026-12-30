<script setup lang="ts">
// 基地经营·基地薪酬标签页容器 (V463/V465/V467 ticket 07/08/09):
// - 持有 baseoperating.payroll (核算): 开放月度算薪、绩效规则、个人定薪、薪资设置、薪资项目、
//   计薪模板、电子工资条、工资发放批 (仅建/删未发批，不可确认实际发放);
// - 仅持有 baseoperating.payconfirm (出纳): 仅开放「工资发放批」页签 (查看/导出打款清单 CSV/确认实际发放)。
import { computed, shallowRef, watch } from 'vue'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import BasePayrollArchivePanel from './BasePayrollArchivePanel.vue'
import BasePayrollConfigPanel from './BasePayrollConfigPanel.vue'
import BasePayrollMonthlyPanel from './BasePayrollMonthlyPanel.vue'
import BasePayrollPayBatchPanel from './BasePayrollPayBatchPanel.vue'
import BasePayrollPerfRulePanel from './BasePayrollPerfRulePanel.vue'
import BasePayrollSlipBatchPanel from './BasePayrollSlipBatchPanel.vue'

defineProps<{ baseId: string }>()

type SubTabKey = 'monthly' | 'perf-rules' | 'archive' | 'settings' | 'items' | 'templates' | 'slip-batches' | 'pay-batches'

const auth = useAuthStore()
const canCalc = computed(() => auth.hasPoint(PT['baseoperating.payroll']))
const canPayConfirm = computed(() => auth.hasPoint(PT['baseoperating.payconfirm']))

const ALL_CALC_TABS: readonly { key: SubTabKey; label: string }[] = [
  { key: 'monthly', label: '月度算薪' },
  { key: 'perf-rules', label: '绩效规则' },
  { key: 'archive', label: '个人定薪' },
  { key: 'settings', label: '薪资设置' },
  { key: 'items', label: '薪资项目' },
  { key: 'templates', label: '计薪模板' },
  { key: 'slip-batches', label: '电子工资条' },
  { key: 'pay-batches', label: '工资发放批' },
]

const SUB_TABS = computed<readonly { key: SubTabKey; label: string }[]>(() => {
  if (canCalc.value) return ALL_CALC_TABS
  if (canPayConfirm.value) return [{ key: 'pay-batches', label: '工资发放批' }]
  return []
})

const subTab = shallowRef<SubTabKey>('monthly')
watch(SUB_TABS, (tabs) => {
  if (tabs.length && !tabs.some((t) => t.key === subTab.value)) {
    subTab.value = tabs[0]?.key ?? 'pay-batches'
  }
}, { immediate: true })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div
      v-if="!baseId"
      class="rounded-[10px] border border-line bg-panel px-4 py-8 text-center text-[13px] text-ink-3"
    >
      当前未选择启用中的基地
    </div>
    <template v-else-if="SUB_TABS.length > 0">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div
          class="inline-flex flex-wrap rounded-[10px] border border-line bg-surface-2/60 p-1"
          role="tablist"
          aria-label="基地薪酬子功能"
        >
          <button
            v-for="t in SUB_TABS"
            :key="t.key"
            type="button"
            role="tab"
            :aria-selected="subTab === t.key"
            class="rounded-[8px] px-3 py-1.5 text-[12.5px] font-medium transition-colors"
            :class="subTab === t.key
              ? 'bg-panel text-accent shadow-xs'
              : 'text-ink-2 hover:text-ink'"
            @click="subTab = t.key"
          >
            {{ t.label }}
          </button>
        </div>
        <span class="text-[12px] text-ink-3">
          {{ canCalc ? '本基地独立计薪账套（无社保/公积金联动）' : '出纳发薪确认视图（仅可查看发放批、导出打款清单及确认发放）' }}
        </span>
      </div>

      <BasePayrollMonthlyPanel
        v-if="subTab === 'monthly' && canCalc"
        :base-id="baseId"
      />
      <BasePayrollPerfRulePanel
        v-else-if="subTab === 'perf-rules' && canCalc"
        :base-id="baseId"
      />
      <BasePayrollArchivePanel
        v-else-if="subTab === 'archive' && canCalc"
        :base-id="baseId"
      />
      <BasePayrollConfigPanel
        v-else-if="subTab === 'settings' && canCalc"
        :base-id="baseId"
        mode="settings"
      />
      <BasePayrollConfigPanel
        v-else-if="subTab === 'items' && canCalc"
        :base-id="baseId"
        mode="items"
      />
      <BasePayrollConfigPanel
        v-else-if="subTab === 'templates' && canCalc"
        :base-id="baseId"
        mode="templates"
      />
      <BasePayrollSlipBatchPanel
        v-else-if="subTab === 'slip-batches' && canCalc"
        :base-id="baseId"
      />
      <BasePayrollPayBatchPanel
        v-else-if="subTab === 'pay-batches' && (canCalc || canPayConfirm)"
        :base-id="baseId"
        :can-create-delete="canCalc"
        :can-confirm-pay="canPayConfirm"
      />
    </template>
  </div>
</template>
