<script setup lang="ts">
// 行内「更多」菜单 — 部门树行与岗位行共用。
// 触发器走默认插槽, 不传则渲染 ⋯ 按钮; 菜单相对触发器 absolute right-0 top-full,
// 翻向走 useFlipUp 单源 (2026-11-30 分页下拉翻向刀: 按裁切容器剩余空间, 不再只量窗口)。
// 关闭时机: 点外部 / Esc / 选中项; 菜单项点击 stopPropagation, 不触发宿主行点击。
import { onBeforeUnmount, ref, watch } from 'vue'
import { ChevronDown } from 'lucide-vue-next'
import { useFlipUp } from '@/composables/useFlipUp'

interface ActionMenuItem {
  key: string
  label: string
  title?: string
  danger?: boolean
  disabled?: boolean
}

const props = defineProps<{ items: ActionMenuItem[] }>()
const emit = defineEmits<{ select: [key: string] }>()

const open = ref(false)
const root = ref<HTMLElement | null>(null)
/** 菜单高 ≈ 项数 × 30px + 上下 padding; 卡内下方空间不够就向上翻 */
const up = useFlipUp(() => root.value, open, () => props.items.length * 30 + 12)

function toggle(): void {
  open.value = !open.value
}

function pick(item: ActionMenuItem): void {
  if (item.disabled) return
  open.value = false
  emit('select', item.key)
}

function onDocClick(e: MouseEvent): void {
  if (open.value && root.value && !root.value.contains(e.target as Node)) open.value = false
}

function onKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape') open.value = false
}

// 监听只在菜单打开期间挂载 —— 树里每行一个菜单, 常驻监听会把 document 上的 handler 堆成百级。
watch(open, (opened) => {
  if (opened) {
    document.addEventListener('click', onDocClick)
    document.addEventListener('keydown', onKeydown)
  } else {
    document.removeEventListener('click', onDocClick)
    document.removeEventListener('keydown', onKeydown)
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <div
    ref="root"
    class="relative inline-block"
  >
    <slot
      name="trigger"
      :toggle="toggle"
      :open="open"
    >
      <button
        type="button"
        class="oa-row-act more"
        :aria-expanded="open"
        aria-haspopup="menu"
        aria-label="更多操作"
        @click="toggle"
      >
        更多<ChevronDown
          class="h-3 w-3 shrink-0"
          aria-hidden="true"
        />
      </button>
    </slot>
    <div
      v-if="open"
      class="absolute right-0 z-[var(--z-popover)] min-w-[124px] overflow-hidden rounded-[10px] border border-line bg-panel py-1 shadow-overlay"
      :class="up ? 'bottom-full mb-1' : 'top-full mt-1'"
      role="menu"
      @click.stop
    >
      <button
        v-for="item in items"
        :key="item.key"
        v-oa-tip="item.title || undefined"
        type="button"
        role="menuitem"
        class="block w-full cursor-pointer px-3 py-1.5 text-left text-[12.5px] hover:bg-panel-2 disabled:cursor-default disabled:opacity-50"
        :class="item.danger ? 'text-down' : 'text-ink-2'"
        :disabled="item.disabled"
        @click="pick(item)"
      >
        {{ item.label }}
      </button>
    </div>
  </div>
</template>
