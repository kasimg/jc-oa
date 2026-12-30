<script setup lang="ts">
// 多行文本唯一档 (2026-11-18 样式统一刀5): .inp 基底 + 定高/封顶内滚/唯一内距字号;
// 零 props, placeholder/maxlength/disabled/class 等一律属性透传; 禁 rows, 不做 auto-grow。
import { ref } from 'vue'

const model = defineModel<string>({ default: '' })
const el = ref<HTMLTextAreaElement | null>(null)

/* 消费方插变量后 ref.focus() 复用 (SysMsgTplModal); 模板 ref 落在组件实例上时 → 转给内层 textarea */
function focus(): void {
  el.value?.focus()
}
defineExpose({ focus })
</script>

<template>
  <textarea
    ref="el"
    v-model="model"
    class="inp min-h-[72px] max-h-[160px] w-full resize-none p-2.5 text-[13px]"
  />
</template>