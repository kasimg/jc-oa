<script lang="ts">
// 模块级打开弹窗栈：统一派发 Escape，保证多层叠加时按一次 Esc 仅关闭最顶层
interface DrawerStackEntry {
  isDiscardOpen: () => boolean
  attemptClose: () => void
}

const openStack: DrawerStackEntry[] = []

function onGlobalKeydown(e: KeyboardEvent): void {
  if (e.key !== 'Escape' || !openStack.length) return
  if (document.querySelector('[role="alertdialog"]')) return
  const top = openStack[openStack.length - 1]!
  if (top.isDiscardOpen()) return
  e.stopPropagation()
  top.attemptClose()
}

function pushToStack(entry: DrawerStackEntry): void {
  if (openStack.includes(entry)) return
  if (openStack.length === 0) {
    window.addEventListener('keydown', onGlobalKeydown)
  }
  openStack.push(entry)
}

function removeFromStack(entry: DrawerStackEntry): void {
  const idx = openStack.indexOf(entry)
  if (idx === -1) return
  openStack.splice(idx, 1)
  if (openStack.length === 0) {
    window.removeEventListener('keydown', onGlobalKeydown)
  }
}
</script>

<script setup lang="ts">
// 通用高密居中弹窗壳 (ADR 0023): 全站右侧抽屉形态已退场，统一为高密度居中弹窗。
// 保留 Drawer.vue 文件名与既有 props 兼容，避免 262 处引用震荡。
// 关闭契约: 点遮罩 / 右上 × / Esc 统一判脏 —— 无改动直接关; 有改动 (dirty) 弹 ConfirmBox;
//   busy (提交中) 一律拦住。底部「取消」钮由消费方自绑 open=false，直接弃改关。
// 例外 closeOnBackdrop opt-in (仅 FlowNodeDrawer 画布节点编辑): 点遮罩无条件关 (busy 仍拦)。
import { computed, onBeforeUnmount, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'

const open = defineModel<boolean>('open')
// size: 四档宽度档位表 (ADR 0023)，消费方永不写 px
const SIZES = { sm: '560px', md: '880px', lg: '1120px', xl: 'min(1600px, 96vw)' } as const
const props = withDefaults(defineProps<{
  title: string
  size?: keyof typeof SIZES
  zIndex?: string
  panelClass?: string
  hideHeader?: boolean
  closeOnBackdrop?: boolean
  dirty?: boolean | (() => boolean)
  busy?: boolean
  /** 遮罩/×/Esc 关闭接管: 传入后由消费方统一判脏确认 (单确认出口), 缺省走内置判脏 */
  beforeClose?: (() => void) | null
}>(), { size: 'md', zIndex: 'z-50', panelClass: '', hideHeader: false, closeOnBackdrop: false, dirty: false, busy: false, beforeClose: null })
const width = computed(() => SIZES[props.size])
const emit = defineEmits<{ close: [] }>()

/** 未保存修改确认层开关 */
const confirmDiscard = shallowRef(false)
/** dirty 求值: 函数按需算 (关闭点击瞬间才序列化比较) */
function isDirty(): boolean {
  const d = props.dirty
  return typeof d === 'function' ? d() : d
}

/** 关闭唯一路径: 先落 model 兜底 (漏绑 @close 的老消费方), 再通知宿主 (清草稿/重置表单在那头) */
function requestClose(): void {
  confirmDiscard.value = false
  open.value = false
  emit('close')
}

/** 遮罩/×/Esc 的统一判脏入口: busy 先拦; beforeClose 优先; 有改动弹 ConfirmBox; 无改动直接关 */
function attemptClose(): void {
  if (props.busy) return
  if (props.beforeClose) {
    props.beforeClose()
    return
  }
  if (isDirty()) {
    confirmDiscard.value = true
    return
  }
  requestClose()
}

/** 点遮罩: closeOnBackdrop 例外无条件关 (busy 仍拦), 其余同 × 判脏 */
function onBackdrop(): void {
  if (props.busy) return
  if (props.closeOnBackdrop) {
    requestClose()
    return
  }
  attemptClose()
}

const stackEntry: DrawerStackEntry = {
  isDiscardOpen: () => confirmDiscard.value,
  attemptClose,
}

watch(open, (v) => {
  if (v) {
    pushToStack(stackEntry)
  } else {
    confirmDiscard.value = false
    removeFromStack(stackEntry)
  }
}, { immediate: true })

onBeforeUnmount(() => {
  removeFromStack(stackEntry)
})
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0"
    :class="zIndex"
    role="dialog"
    aria-modal="true"
    :aria-label="title"
  >
    <div
      class="absolute inset-0 bg-ink/35 print:hidden"
      @click="onBackdrop()"
    />
    <div
      class="sd-print-wrap pointer-events-none absolute inset-0 flex items-center justify-center p-2 sm:p-4 print:static print:block print:p-0"
    >
      <div
        class="sd-print-surface pointer-events-auto flex max-h-[92vh] max-w-[calc(100vw-2rem)] flex-col overflow-hidden rounded-[10px] bg-panel shadow-[0_20px_52px_rgba(15,35,34,.22),0_0_0_1px_rgba(15,35,34,.08)] print:max-h-none print:w-full print:overflow-visible print:rounded-none print:shadow-none"
        :class="panelClass"
        :style="{ width }"
      >
        <div
          v-if="!hideHeader"
          class="flex h-[40px] shrink-0 items-center justify-between gap-3 border-b border-line px-[14px] print:hidden"
        >
          <div class="flex min-w-0 flex-1 items-center gap-2 overflow-hidden">
            <div class="shrink-0 truncate text-[13.5px] font-bold text-ink">
              {{ title }}
            </div>
            <div
              v-if="$slots.subtitle"
              class="min-w-0 flex-1 truncate text-[12px] text-ink-3"
            >
              <slot name="subtitle" />
            </div>
          </div>
          <button
            type="button"
            class="icon-btn shrink-0"
            aria-label="关闭"
            @click="attemptClose()"
          >
            <X class="h-4 w-4" />
          </button>
        </div>
        <!-- hideHeader 时由消费方自管顶/底栏布局（如 SettleWideModal 含打印隔离与双行底栏） -->
        <template v-if="hideHeader">
          <slot :attempt-close="attemptClose" />
        </template>
        <template v-else>
          <div class="min-h-0 flex-1 overflow-y-auto px-[14px] py-[12px]">
            <slot :attempt-close="attemptClose" />
          </div>
          <div
            v-if="$slots.footer"
            class="flex h-[44px] shrink-0 items-center border-t border-line bg-page/70 px-[14px]"
          >
            <div class="min-w-0 flex-1">
              <slot name="footer" />
            </div>
          </div>
        </template>
      </div>
    </div>
    <ConfirmBox
      v-if="confirmDiscard"
      title="放弃未保存的修改？"
      consequence="关闭后本次填写的内容将丢失。"
      cancel-text="继续编辑"
      ok-text="放弃并关闭"
      @close="confirmDiscard = false"
      @ok="requestClose()"
    />
  </div>
</template>

<style>
@media print {
  body:has(.sd-print-surface) * {
    visibility: hidden !important;
  }
  body:has(.sd-print-surface) .sd-print-surface,
  body:has(.sd-print-surface) .sd-print-surface * {
    visibility: visible !important;
  }
  body:has(.sd-print-surface) .sd-print-wrap {
    position: static !important;
    display: block !important;
  }
  body:has(.sd-print-surface) .sd-print-surface {
    position: absolute !important;
    left: 0 !important;
    top: 0 !important;
    width: 100% !important;
    max-height: none !important;
    overflow: visible !important;
  }
}
</style>
