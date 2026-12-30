<script setup lang="ts">
// 调价原因输入块 (ADR 0013): 项目/供应商/区间/删除确认共用同一 label+input 结构, 仅文案/错误态不同.
const model = defineModel<string>({ default: '' })
withDefaults(defineProps<{
  label?: string
  placeholder?: string
  error?: boolean
  tall?: boolean
}>(), { label: '调价原因', placeholder: '', error: false, tall: false })
</script>

<template>
  <div>
    <label class="text-[12.5px] font-semibold text-ink-2">{{ label }}</label>
    <input
      v-model="model"
      class="inp mt-1.5 w-full text-[13px]"
      :class="[tall ? 'h-10' : 'h-9', { 'border-down': error }]"
      maxlength="500"
      :placeholder="placeholder"
    >
  </div>
</template>
