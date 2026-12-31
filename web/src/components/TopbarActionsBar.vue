<script setup lang="ts">
// 顶栏单行页面/栏目动作条 — 0 项不渲染；仅 1 项直显；≥2 项至多常驻首个 primary（非 secondary 优先），其余收进「更多 ▾」。
import { computed, onBeforeUnmount, onMounted, shallowRef } from 'vue'
import { ChevronDown } from 'lucide-vue-next'
import type { TopbarActionItem } from '@/components/topbarActionsBridge'

const props = defineProps<{
  actions: TopbarActionItem[]
}>()

const moreOpen = shallowRef(false)
const rootRef = shallowRef<HTMLElement | null>(null)

const visibleActions = computed<TopbarActionItem[]>(() => {
  const list = props.actions
  if (list.length === 0) return []
  if (list.length === 1) return list.slice(0, 1)
  const pinned = list.filter((a) => a.pinned)
  if (pinned.length > 0) {
    const extraPrimary = list.find((a) => !a.pinned && a.primary && !a.secondary)
      ?? list.find((a) => !a.pinned && a.primary)
    const chosen = new Set(pinned.map((a) => a.id))
    if (extraPrimary) chosen.add(extraPrimary.id)
    return list.filter((a) => chosen.has(a.id))
  }
  const primary = list.find((a) => a.primary && !a.secondary) ?? list.find((a) => a.primary)
  return primary ? [primary] : []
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
      :aria-busy="item.loading || undefined"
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
        <span>更多</span>
        <ChevronDown
          class="h-3.5 w-3.5 shrink-0 transition-transform"
          :class="moreOpen ? 'rotate-180' : ''"
        />
      </button>

      <div
        v-if="moreOpen"
        role="menu"
        class="absolute right-0 top-[36px] z-[var(--z-popover)] min-w-[140px] overflow-hidden rounded-lg border border-line bg-panel p-1 shadow-overlay"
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
          :aria-busy="item.loading || undefined"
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
