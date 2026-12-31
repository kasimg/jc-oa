<script setup lang="ts">
// 预设 1 · 上方标签表单字段原语 (ADR 0025 §3):
// 上方 12px 加粗标签 (必填 * 紧随标签) + 独立描边控件槽位 + 就近报错红字 (data-error="true" 供首错聚焦)。
import { computed } from 'vue'

const props = withDefaults(defineProps<{
  label?: string
  required?: boolean
  error?: string
  hint?: string
  span?: 1 | 2 | 3 | 'full'
  forId?: string
}>(), {
  label: '',
  required: false,
  error: '',
  hint: '',
  span: 1,
  forId: undefined,
})

const spanCls = computed(() => {
  if (props.span === 'full') return 'col-span-full'
  if (props.span === 2) return 'sm:col-span-2'
  if (props.span === 3) return 'sm:col-span-3'
  return ''
})
</script>

<template>
  <div
    class="min-w-0"
    :class="spanCls"
    :data-error="error ? 'true' : undefined"
  >
    <label
      v-if="label"
      :for="forId"
      class="mb-1 block text-[12px] font-semibold leading-[1.35] text-ink"
    >
      {{ label }}<span
        v-if="required"
        class="ml-0.5 text-down"
      >*</span>
    </label>
    <slot />
    <p
      v-if="error"
      class="oa-field-error mt-1 text-[11px] font-medium leading-[1.35] text-down"
    >
      {{ error }}
    </p>
    <p
      v-else-if="hint"
      class="mt-1 text-[11px] leading-[1.35] text-ink-3"
    >
      {{ hint }}
    </p>
  </div>
</template>
