<script setup lang="ts">
// 基地考勤月报顶部年月与考勤组选择器：在接入左侧筛选栏和独立挂载回退态之间复用同一份控件。
import OaSelect from '@/components/OaSelect.vue'

defineProps<{
  year: string
  month: string
  groupId: string
  yearOpts: { v: string; t: string }[]
  monthOpts: readonly { v: string; t: string }[]
  groupOpts: { v: string; t: string }[]
  fallbackYear: string
  fallbackMonth: string
}>()

const emit = defineEmits<{
  'update:year': [v: string]
  'update:month': [v: string]
  'update:groupId': [v: string]
}>()
</script>

<template>
  <div class="flex flex-wrap items-center gap-2">
    <OaSelect
      class="iw-s"
      size="md"
      :options="yearOpts"
      :model-value="year"
      @update:model-value="(v: string) => emit('update:year', v || fallbackYear)"
    />
    <OaSelect
      class="iw-s"
      size="md"
      :options="[...monthOpts]"
      :model-value="month"
      @update:model-value="(v: string) => emit('update:month', v || fallbackMonth)"
    />
    <OaSelect
      class="iw-m"
      size="md"
      placeholder="全部基地考勤组"
      :options="groupOpts"
      :model-value="groupId"
      @update:model-value="(v: string) => emit('update:groupId', v)"
    />
    <slot />
  </div>
</template>
