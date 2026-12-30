<script setup lang="ts">
// 凭证栅格容器 (ADR 0023): 高密度「浅灰左标签列 + 右控件列」共享 1px 细线表单栅格。
// 支持 2 列 (md 默认) / 3 列 (lg); 容器不设 overflow:hidden 以保证内部 OaSelect/MultiSelect 弹层不被裁切。
import { computed } from 'vue'

const props = withDefaults(defineProps<{
  cols?: '2' | '3' | 2 | 3
  /** 左侧标签列宽 (缺省 90px) */
  labelWidth?: string
}>(), {
  cols: '2',
  labelWidth: undefined,
})

const gridCls = computed(() => (String(props.cols) === '3' ? 'oa-vgrid-3' : 'oa-vgrid-2'))
const gridStyle = computed(() => (props.labelWidth ? { '--oa-vgrid-lw': props.labelWidth } : undefined))
</script>

<template>
  <div
    class="oa-vgrid"
    :class="gridCls"
    :style="gridStyle"
  >
    <slot />
  </div>
</template>
