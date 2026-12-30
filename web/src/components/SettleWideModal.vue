<script setup lang="ts">
// 结算域共享超大居中宽弹窗壳 (2026-12-30):
// 基于 Drawer.vue (size="xl" + hideHeader), 统一极简顶栏 (#nav / #crumb / #tools + 内置关闭钮)、
// 可滚动主体 (#default) 与固定底栏 (#footer + #footer-hint), 并完整透传 dirty / busy / beforeClose / zIndex 与打印隔离。
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'

const open = defineModel<boolean>('open')

withDefaults(defineProps<{
  title: string
  dirty?: boolean | (() => boolean)
  busy?: boolean
  beforeClose?: (() => void) | null
  zIndex?: string
}>(), {
  dirty: false,
  busy: false,
  beforeClose: null,
  zIndex: undefined,
})

const emit = defineEmits<{ close: [] }>()
</script>

<template>
  <Drawer
    v-model:open="open"
    :title="title"
    size="xl"
    hide-header
    :dirty="dirty"
    :busy="busy"
    :before-close="beforeClose"
    :z-index="zIndex"
    @close="emit('close')"
  >
    <template #default="{ attemptClose }">
      <div class="flex max-h-[92vh] min-h-0 flex-1 flex-col print:max-h-none">
        <!-- 1. 极简顶栏（左导航 / 面包屑 / 右工具 + 内置关闭钮） -->
        <div class="flex h-[40px] shrink-0 items-center gap-2.5 border-b border-line bg-page/70 px-[14px] print:hidden">
          <slot
            name="nav"
            :attempt-close="attemptClose"
          />

          <div
            v-if="$slots.crumb"
            class="flex min-w-0 items-center gap-1.5 overflow-hidden text-[12px] text-ink-3"
          >
            <slot name="crumb" />
          </div>

          <div class="ml-auto flex shrink-0 items-center gap-2">
            <slot
              name="tools"
              :attempt-close="attemptClose"
            />
            <button
              v-oa-tip="'关闭 (Esc)'"
              type="button"
              class="inline-flex h-[28px] w-[28px] items-center justify-center rounded-[7px] text-ink-3 hover:bg-panel-2 hover:text-ink disabled:cursor-not-allowed disabled:opacity-40"
              aria-label="关闭"
              :disabled="busy"
              @click="attemptClose()"
            >
              <X class="h-4 w-4" />
            </button>
          </div>
        </div>

        <!-- 2. 可滚动主体 -->
        <div
          class="min-h-0 flex-1 space-y-2.5 overflow-y-auto px-[14px] py-[12px] print:overflow-visible print:px-0 print:py-2"
        >
          <slot :attempt-close="attemptClose" />
        </div>

        <!-- 3. 固定底栏（主行 + 可选细字提示行） -->
        <div
          v-if="$slots.footer || $slots['footer-hint']"
          class="flex min-h-[44px] shrink-0 flex-col justify-center border-t border-line bg-page/70 px-[14px] py-2 print:hidden"
        >
          <div
            v-if="$slots.footer"
            class="flex flex-wrap items-center gap-2"
          >
            <slot
              name="footer"
              :attempt-close="attemptClose"
            />
          </div>
          <div
            v-if="$slots['footer-hint']"
            class="mt-1.5 flex flex-wrap items-center justify-between gap-2 text-[11px]"
          >
            <slot name="footer-hint" />
          </div>
        </div>

        <slot name="extra" />
      </div>
    </template>
  </Drawer>
</template>
