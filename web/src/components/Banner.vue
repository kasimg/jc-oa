<script setup lang="ts">
// 横幅展示件 (2026-11-16 全景 §14 定稿 — 展示件+语义薄壳两层, DataLoadBanner 保留全局态走本件渲染;
// 手写横幅 utility 串禁绝): 横幅 = 常驻状态条 (浅底 + 图标 + 文字 + 可带动作钮), 纯展示零业务知识 —
// tone 三档语义色, 默认槽 = 文字区, #actions = 动作钮右挂。位置口径归 banner-pos: 有签页 = PageTabs
// 默认槽第一子, 无签页 = PageHeader 正下第一元素, 全宽。
import { computed } from 'vue'
import { AlertTriangle, CircleCheck, Info, XCircle } from 'lucide-vue-next'

const props = defineProps<{
  /** 语义色档: warn = 警示 / info = 提示 / up = 正向 / down = 失败 (二轮定案 11) */
  tone: 'warn' | 'info' | 'up' | 'down'
}>()

/** tone → 视觉类 (设计令牌单源; soft 底 = 内嵌横幅专用带透明度, E4 浮层禁 soft 不适用于本件) */
const toneClass = computed(() => ({
  warn: 'border-warn/30 bg-warn-soft text-warn',
  info: 'border-info/30 bg-info-soft text-info',
  up: 'border-up/30 bg-up-soft text-up',
  down: 'border-down/30 bg-down-soft text-down',
})[props.tone])

/** 图标随 tone (二轮定案 11): 映射单源住组件, 消费方零改动 */
const toneIcon = computed(() => ({ warn: AlertTriangle, info: Info, up: CircleCheck, down: XCircle })[props.tone])
</script>

<template>
  <div
    class="flex flex-wrap items-center gap-2.5 rounded-[10px] border px-3.5 py-2 text-[12.5px] font-semibold leading-[1.55]"
    :class="toneClass"
    role="alert"
  >
    <component
      :is="toneIcon"
      class="h-4 w-4 shrink-0"
    />
    <div class="min-w-0 flex-1 break-all">
      <slot />
    </div>
    <div
      v-if="$slots.actions"
      class="ml-auto flex shrink-0 items-center gap-2"
    >
      <slot name="actions" />
    </div>
  </div>
</template>
