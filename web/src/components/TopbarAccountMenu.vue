<script setup lang="ts">
// 顶栏头像个人菜单 — 仅渲染头像图标按钮，点击弹出姓名/角色/账号与退出登录。
import { onBeforeUnmount, onMounted, shallowRef } from 'vue'
import { LogOut } from 'lucide-vue-next'
import type { Account } from '@/stores/auth'

defineProps<{
  account: Account
}>()

const emit = defineEmits<{
  logout: []
}>()

const open = shallowRef(false)
const rootRef = shallowRef<HTMLElement | null>(null)

function toggle(): void {
  open.value = !open.value
}

function close(): void {
  open.value = false
}

function onDocClick(e: MouseEvent): void {
  if (!open.value) return
  const target = e.target as Node | null
  if (rootRef.value && target && !rootRef.value.contains(target)) {
    close()
  }
}

function onDocKeydown(e: KeyboardEvent): void {
  if (open.value && e.key === 'Escape') close()
}

function onLogout(): void {
  close()
  emit('logout')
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
    ref="rootRef"
    class="relative shrink-0"
  >
    <button
      type="button"
      class="grid h-[34px] w-[34px] cursor-pointer place-items-center rounded-[30%] border-0 bg-gradient-to-br from-accent-2 to-accent text-[12.5px] font-semibold text-white shadow-card transition-opacity hover:opacity-90"
      aria-label="个人菜单"
      :aria-expanded="open"
      aria-haspopup="menu"
      data-test="account-menu-btn"
      @click.stop="toggle"
    >
      {{ account.name.slice(0, 1) }}
    </button>

    <div
      v-if="open"
      role="menu"
      class="absolute right-0 top-[42px] z-[var(--z-popover)] w-[220px] overflow-hidden rounded-lg border border-line bg-panel shadow-overlay"
      data-test="account-menu-pop"
      @click.stop
    >
      <div class="border-b border-line px-[14px] py-3">
        <div
          class="truncate text-[13.5px] font-semibold text-ink"
          data-test="account-menu-name"
        >
          {{ account.name }}
        </div>
        <div
          class="mt-0.5 truncate text-[12px] text-ink-2"
          data-test="account-menu-role"
        >
          {{ account.role }}
        </div>
        <div
          class="mt-0.5 truncate text-[11.5px] text-ink-3"
          data-test="account-menu-user"
        >
          {{ account.user }}
        </div>
      </div>
      <div class="p-1.5">
        <button
          type="button"
          role="menuitem"
          class="flex w-full cursor-pointer items-center gap-2 rounded-sm border-0 bg-transparent px-2.5 py-2 text-left text-[13px] text-ink-2 transition-colors hover:bg-panel-2 hover:text-down"
          data-test="account-logout-btn"
          @click="onLogout"
        >
          <LogOut class="h-4 w-4 shrink-0" />
          <span>退出登录</span>
        </button>
      </div>
    </div>
  </div>
</template>
