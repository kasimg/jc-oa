<script setup lang="ts">
// 基地门户左侧可收起 FilterRail 筛选栏：
// 统一承载所有页内筛选条件，取消页内悬浮/吸顶筛选条；收起后退为原位窄竖条把手。
import { ref } from 'vue'
import { ChevronLeft, Filter } from 'lucide-vue-next'

withDefaults(
  defineProps<{
    title?: string
    activeCount?: number
  }>(),
  {
    title: '筛选',
    activeCount: 0,
  },
)

const emit = defineEmits<{
  clear: []
}>()

const collapsed = ref(false)
</script>

<template>
  <button
    v-if="collapsed"
    type="button"
    class="flex h-full w-[30px] shrink-0 flex-col items-center gap-2 border-r border-line bg-bg pt-3.5 text-ink-2 hover:bg-panel-2"
    title="展开筛选栏"
    @click="collapsed = false"
  >
    <Filter class="h-3.5 w-3.5" />
    <span
      class="text-[11px] font-medium tracking-[0.15em]"
      style="writing-mode: vertical-rl"
    >
      {{ title }}<template v-if="activeCount > 0">（{{ activeCount }}）</template>
    </span>
  </button>

  <aside
    v-else
    class="flex h-full w-[204px] shrink-0 flex-col border-r border-line bg-bg"
    aria-label="左侧筛选栏"
  >
    <div class="flex h-[60px] shrink-0 items-center justify-between border-b border-line px-3">
      <div class="flex items-center gap-1.5 text-[13px] font-semibold text-ink">
        <Filter class="h-3.5 w-3.5 text-accent" />
        <span>{{ title }}</span>
        <span
          v-if="activeCount > 0"
          class="rounded-full bg-accent-soft px-1.5 py-0.5 text-[10.5px] font-semibold text-accent"
        >
          {{ activeCount }}
        </span>
      </div>
      <div class="flex items-center gap-1">
        <button
          v-if="activeCount > 0"
          type="button"
          class="rounded px-1.5 py-0.5 text-[11px] text-accent hover:bg-accent-soft"
          @click="emit('clear')"
        >
          重置
        </button>
        <button
          type="button"
          class="flex h-6 w-6 items-center justify-center rounded-md text-ink-3 hover:bg-panel-2 hover:text-ink"
          title="收起筛选栏"
          @click="collapsed = true"
        >
          <ChevronLeft class="h-4 w-4" />
        </button>
      </div>
    </div>

    <div class="flex-1 overflow-y-auto">
      <slot />
    </div>
  </aside>
</template>
