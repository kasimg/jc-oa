<script setup lang="ts">
import { computed } from 'vue'

// 行模板 (零视觉): 行内 ≤2 卡靠使用方自觉, 不做运行时校验
const props = withDefaults(defineProps<{
  template?: 'full' | 'half' | 'split'
}>(), { template: 'full' })

const TEMPLATE_CLS: Record<'full' | 'half' | 'split', string> = {
  full: 'grid-cols-1',
  half: 'grid-cols-1 md:grid-cols-2',
  split: 'grid-cols-1 md:grid-cols-[1.4fr_1fr]',
}

/** 窄容器自动回落单列 (md 断点以下全是 full), 不用页面自己判宽 */
const rowCls = computed(() => TEMPLATE_CLS[props.template])
</script>

<template>
  <div
    class="grid gap-4"
    :class="rowCls"
  >
    <slot />
  </div>
</template>
