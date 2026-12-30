<script setup lang="ts" generic="T">
// 底部悬浮批量操作栏: 从 OaTable 抽出 (控行红线), 仅在有勾选时于分页区上方居中悬浮显示,
// 占据独立 flex-none 行以保证末行与分页控件不被遮挡, 清空勾选后整条卸载释放占位。
// 不使用 Teleport 挂 body, 避免路由/KeepAlive 切换时残留上一列表的操作栏。
import { X } from 'lucide-vue-next'
import OaBatchAssign from '@/components/OaBatchAssign.vue'
import type { OaCol } from '@/components/oaTableTypes'

withDefaults(defineProps<{
  count: number
  showBatchAssign?: boolean
  assignCols?: OaCol<T>[]
}>(), {
  showBatchAssign: false,
  assignCols: () => [],
})

const assignOpen = defineModel<boolean>('assignOpen', { default: false })

const emit = defineEmits<{
  clear: []
  applyAssign: [payload: { col: OaCol<T>; value: string | number }]
}>()
</script>

<template>
  <div
    data-test="floating-batch-bar"
    role="region"
    aria-label="批量操作"
    class="pointer-events-none sticky bottom-4 z-3 flex flex-none justify-center px-list-pad py-2"
  >
    <div class="pointer-events-auto flex max-w-full flex-wrap items-center justify-center gap-3 rounded-[10px] border border-accent/25 bg-bg/95 px-4 py-1.5 text-[12.5px] font-semibold text-accent shadow-[0_6px_20px_rgba(15,23,42,0.12)] backdrop-blur-sm">
      <span class="whitespace-nowrap">已选 {{ count }} 项</span>
      <slot />
      <OaBatchAssign
        v-if="showBatchAssign && assignCols.length && assignOpen"
        :cols="assignCols"
        @apply="(p) => emit('applyAssign', p)"
        @cancel="assignOpen = false"
      />
      <button
        v-else-if="showBatchAssign && assignCols.length"
        type="button"
        class="btn xs"
        @click="assignOpen = true"
      >
        批量赋值
      </button>
      <button
        type="button"
        class="inline-flex items-center gap-1 whitespace-nowrap text-ink-3 transition-colors hover:text-ink"
        @click="emit('clear')"
      >
        <X
          class="h-3 w-3"
          aria-hidden="true"
        />清除选择
      </button>
    </div>
  </div>
</template>
