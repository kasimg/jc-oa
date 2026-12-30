<script setup lang="ts">
// 顶栏单行页面/栏目动作条 — 常用操作直接展示，低频(secondary)或超限操作收进「更多」下拉。
import { computed, onBeforeUnmount, onMounted, shallowRef } from 'vue'
import { MoreHorizontal } from 'lucide-vue-next'
import type { TopbarActionItem } from '@/components/topbarActionsBridge'

const props = withDefaults(defineProps<{
  actions: TopbarActionItem[]
  /** 顶栏直接展示的常规动作上限（超出部分自动收进「更多」） */
  maxVisible?: number
}>(), {
  maxVisible: 3,
})

const moreOpen = shallowRef(false)
const rootRef = shallowRef<HTMLElement | null>(null)

const visibleActions = computed<TopbarActionItem[]>(() => {
  const normal = props.actions.filter((a) => !a.secondary)
  return normal.slice(0, Math.max(0, props.maxVisible))
})

const overflowActions = computed<TopbarActionItem[]>(() => {
  const visibleIds = new Set(visibleActions.value.map((a) => a.id))
  return props.actions.filter((a) => !visibleIds.has(a.id))
})

function closeMore(): void {
  moreOpen.value = false
}

function runOverflow(item: TopbarActionItem): void {
  if (item.disabled) return
  closeMore()
  item.onClick()
}

function onDocClick(e: MouseEvent): void {
  if (!moreOpen.value) return
  const target = e.target as Node | null
  if (rootRef.value && target && !rootRef.value.contains(target)) {
    closeMore()
  }
}

function onDocKeydown(e: KeyboardEvent): void {
  if (moreOpen.value && e.key === 'Escape') closeMore()
}

onMounted(() => {
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onDocKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onDocKeydown)
})
</script>

<template>
  <div
    v-if="actions.length"
    ref="rootRef"
    class="relative flex shrink-0 items-center gap-1.5 whitespace-nowrap"
    data-test="topbar-actions"
  >
    <button
      v-for="item in visibleActions"
      :key="item.id"
      type="button"
      class="btn sm shrink-0 whitespace-nowrap"
      :class="item.primary ? 'primary' : ''"
      :disabled="item.disabled"
      data-test="topbar-action-btn"
      @click="item.onClick()"
    >
      <component
        :is="item.icon"
        v-if="item.icon"
        class="h-3.5 w-3.5 shrink-0"
        :class="item.loading ? 'animate-spin' : ''"
      />
      <span>{{ item.label }}</span>
    </button>

    <template v-if="overflowActions.length">
      <button
        type="button"
        class="btn sm shrink-0 whitespace-nowrap"
        :aria-expanded="moreOpen"
        aria-haspopup="menu"
        aria-label="更多操作"
        data-test="topbar-more-btn"
        @click.stop="moreOpen = !moreOpen"
      >
        <MoreHorizontal class="h-3.5 w-3.5 shrink-0" />
        <span>更多</span>
      </button>

      <div
        v-if="moreOpen"
        role="menu"
        class="absolute right-0 top-[36px] z-60 min-w-[140px] overflow-hidden rounded-lg border border-line bg-panel p-1 shadow-overlay"
        data-test="topbar-more-menu"
        @click.stop
      >
        <button
          v-for="item in overflowActions"
          :key="item.id"
          type="button"
          role="menuitem"
          class="flex w-full cursor-pointer items-center gap-2 rounded-sm border-0 bg-transparent px-2.5 py-1.5 text-left text-[13px] text-ink transition-colors hover:bg-panel-2 disabled:cursor-not-allowed disabled:opacity-50"
          :disabled="item.disabled"
          data-test="topbar-more-item"
          @click="runOverflow(item)"
        >
          <component
            :is="item.icon"
            v-if="item.icon"
            class="h-3.5 w-3.5 shrink-0"
            :class="item.loading ? 'animate-spin' : ''"
          />
          <span>{{ item.label }}</span>
        </button>
      </div>
    </template>
  </div>
</template>
