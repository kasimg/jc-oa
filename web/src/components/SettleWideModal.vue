<script setup lang="ts">
// 结算域共享超大居中宽弹窗壳 (ADR 0025 · 薄封装):
// 直接复用 Drawer.vue (size="xl") 的预设 1 顶底栏与双行底栏 (#nav / #crumb / #tools / #footer / #footer-hint / #extra),
// 不再维护第二套顶底栏样式；完整透传 dirty / busy / beforeClose / zIndex / module 与打印隔离。
import Drawer from '@/components/Drawer.vue'
import type { ModuleColorKey } from '@/composables/useModalForm'

const open = defineModel<boolean>('open')

withDefaults(defineProps<{
  title: string
  module?: ModuleColorKey
  dirty?: boolean | (() => boolean)
  busy?: boolean
  beforeClose?: (() => void) | null
  zIndex?: string
}>(), {
  module: undefined,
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
    :module="module"
    :dirty="dirty"
    :busy="busy"
    :before-close="beforeClose"
    :z-index="zIndex"
    @close="emit('close')"
  >
    <template
      v-if="$slots.nav"
      #nav="{ attemptClose }"
    >
      <slot
        name="nav"
        :attempt-close="attemptClose"
      />
    </template>
    <template
      v-if="$slots.crumb"
      #crumb
    >
      <slot name="crumb" />
    </template>
    <template
      v-if="$slots.tools"
      #tools="{ attemptClose }"
    >
      <slot
        name="tools"
        :attempt-close="attemptClose"
      />
    </template>
    <template #default="{ attemptClose }">
      <slot :attempt-close="attemptClose" />
    </template>
    <template
      v-if="$slots.footer"
      #footer="{ attemptClose }"
    >
      <div class="flex flex-wrap items-center gap-2">
        <slot
          name="footer"
          :attempt-close="attemptClose"
        />
      </div>
    </template>
    <template
      v-if="$slots['footer-hint']"
      #footer-hint
    >
      <slot name="footer-hint" />
    </template>
    <template
      v-if="$slots.extra"
      #extra
    >
      <slot name="extra" />
    </template>
  </Drawer>
</template>
