<script setup lang="ts">
// 请假资格字段（配给刀③ · 自 ApprovalApplyModal 抽出, 巨文件闸倒逼）:
// 按假种显隐 —— 婚假登记日期+再婚 / 产假子类型+多胞胎 / 丧假亲属+去世日期。
// 键照后端 ApprovalLeaveRuleTexts, 天数规则由后端自动核算; 必填缺失不预检, 交后端 APR-1109~1122 原句上屏。
import { computed } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { LEAVE_CODES, MATERNITY_KIND_OPTIONS, RELATIVE_TYPE_OPTIONS } from '@/data/leave'

/** 三个假种字段 (form 子集; 父级 reactive 直传, 组件内 v-model 直写生效) */
const props = defineProps<{
  leaveType: number
  marriageDate: string
  reMarried: boolean
  maternityKind: number
  babies: number
  relativeType: number
  deathDate: string
}>()
const emit = defineEmits<{
  'update:marriageDate': [v: string]
  'update:reMarried': [v: boolean]
  'update:maternityKind': [v: number]
  'update:babies': [v: number]
  'update:relativeType': [v: number]
  'update:deathDate': [v: string]
}>()

const isMarriage = computed(() => props.leaveType === LEAVE_CODES.marriage)
const isMaternity = computed(() => props.leaveType === LEAVE_CODES.maternity)
const isBereavement = computed(() => props.leaveType === LEAVE_CODES.bereavement)

const maternityKindOpts = [
  { v: '0', t: '请选择' },
  ...MATERNITY_KIND_OPTIONS.map((k) => ({ v: String(k.code), t: k.label })),
]
const relativeTypeOpts = [
  { v: '0', t: '请选择' },
  ...RELATIVE_TYPE_OPTIONS.map((r) => ({ v: String(r.code), t: r.label })),
]
</script>

<template>
  <div
    v-if="isMarriage"
    class="mt-3 grid grid-cols-2 gap-3"
  >
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">结婚登记日期<span class="text-down">*</span></label>
      <OaDateField
        :model-value="marriageDate"
        title="以结婚证为准；婚假须在职期间结婚、注册日起一年内、一次休满"
        @update:model-value="emit('update:marriageDate', $event)"
      />
    </div>
    <label class="flex items-end gap-2 pb-2 text-[13px] text-ink">
      <input
        :checked="reMarried"
        type="checkbox"
        class="h-4 w-4 accent-accent"
        @change="emit('update:reMarried', ($event.target as HTMLInputElement).checked)"
      >
      再婚（按 3 天核算）
    </label>
  </div>
  <div
    v-if="isMaternity"
    class="mt-3 grid grid-cols-2 gap-3"
  >
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">产假子类型<span class="text-down">*</span></label>
      <OaSelect
        :model-value="String(maternityKind)"
        class="w-full"
        size="md"
        :options="maternityKindOpts"
        @update:model-value="emit('update:maternityKind', Number($event))"
      />
    </div>
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">多胞胎数</label>
      <input
        :value="babies"
        class="inp h-9 w-full text-[13px]"
        type="number"
        min="0"
        step="1"
        placeholder="活产婴儿数，单胎填 0 或留空"
        @input="emit('update:babies', Number(($event.target as HTMLInputElement).value))"
      >
    </div>
  </div>
  <div
    v-if="isBereavement"
    class="mt-3 grid grid-cols-2 gap-3"
  >
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">亲属关系<span class="text-down">*</span></label>
      <OaSelect
        :model-value="String(relativeType)"
        class="w-full"
        size="md"
        :options="relativeTypeOpts"
        @update:model-value="emit('update:relativeType', Number($event))"
      />
    </div>
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">去世日期<span class="text-down">*</span></label>
      <OaDateField
        :model-value="deathDate"
        title="丧假须在去世一个月内发起；一般 3 天，路途遥远最多 6 天"
        @update:model-value="emit('update:deathDate', $event)"
      />
    </div>
  </div>
</template>
