<script setup lang="ts">
// 通用右侧抽屉壳 — 自 CustomerDrawer 自绘结构抽出 (走查反馈: 表单侧边栏化第一批, 本批只迁新建项目/资产流转两件)
// 契约 (2026-12-22 抽屉遮罩判脏刀, 翻 0923-3#3 旧契约): 点遮罩/右上 × 统一判脏 ——
//   无改动直接关; 有改动 (dirty) 弹 ConfirmBox 确认是否放弃; busy (提交中) 一律拦住不响应。
//   底部「取消」钮由消费方自绑 open=false, 仍直接弃改关。
// 例外 closeOnBackdrop opt-in (仅编辑器类浅上下文抽屉, 现只 FlowNodeDrawer 画布节点编辑 —— 用户拍板点空白即回画布):
//   点遮罩无条件关, 不受 dirty 影响 (busy 仍拦)。
// 2026-11-12 × 根治: 关闭路径先写 model 再 emit —— 消费方漏绑 @close 原先 × 成死钮 (参保面板 5 抽屉实撞),
//   现降级为照常关; 双绑方幂等, v-model 方仍由父级 prop 回流驱动 (useModel 带 onUpdate 时不写 localValue)。
import { computed, onBeforeUnmount, onMounted, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'

const open = defineModel<boolean>('open')
// size: 三档宽度档位表 (K1 定稿), 消费方永不写 px, 全站 56 用点已按值档归档 (600~640→sm, 720~880→md, 960~1120→lg)
const SIZES = { sm: '560px', md: '880px', lg: '1120px' } as const
// zIndex: 叠层场景收编自绘壳用 (assets 详情 z-40 / SettleBillActModal 抽屉态 z-[60]), 缺省不变存量零感知
// panelClass: 面板 div 附加类, 缺省不变存量零感知 (窄窗封顶已由壳内 max-w 接管, 消费方不再自带)
// variant: 缺省 drawer (右侧抽屉); dialog 为按 size 定宽的常规居中弹窗; modal 为居中宽弹窗 (含打印容器, 均复用同一遮罩判脏与 busy 协议)
// hideHeader: 仅当消费方需要自绘紧凑顶栏 (如含上下翻单/打印按钮) 时关闭默认头
// dirty: 表单有无未保存改动 (传函数按需算, 不建响应式依赖; 缺省 false = 只读/无表单抽屉)
// busy: 提交中锁关 (遮罩/× 拦截不响应)
const props = withDefaults(defineProps<{
  title: string
  size?: keyof typeof SIZES
  zIndex?: string
  panelClass?: string
  variant?: 'drawer' | 'dialog' | 'modal'
  hideHeader?: boolean
  closeOnBackdrop?: boolean
  dirty?: boolean | (() => boolean)
  busy?: boolean
  /** 遮罩/× 关闭接管: 传入后由消费方统一判脏确认 (单确认出口), 缺省走内置判脏 */
  beforeClose?: (() => void) | null
}>(), { size: 'md', zIndex: 'z-50', panelClass: '', variant: 'drawer', hideHeader: false, closeOnBackdrop: false, dirty: false, busy: false, beforeClose: null })
const width = computed(() => SIZES[props.size])
const isModal = computed(() => props.variant === 'modal')
const isDialog = computed(() => props.variant === 'dialog')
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

/** 遮罩/× 的统一判脏入口: busy 先拦; 有改动弹 ConfirmBox; 无改动直接关 */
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

/** 居中弹窗 (modal/dialog) 支持 Esc 关窗 (同 × 判脏协议; 上层有 alertdialog 确认框时不抢键) */
function onKeydown(e: KeyboardEvent): void {
  if (!open.value || (!isModal.value && !isDialog.value) || confirmDiscard.value) return
  if (e.key === 'Escape') {
    if (document.querySelector('[role="alertdialog"]')) return
    e.stopPropagation()
    attemptClose()
  }
}

onMounted(() => { window.addEventListener('keydown', onKeydown) })
onBeforeUnmount(() => { window.removeEventListener('keydown', onKeydown) })

watch(open, (v) => {
  if (!v) confirmDiscard.value = false
})
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0"
    :class="[zIndex, isDialog ? 'grid place-items-center p-4' : '']"
    :role="isDialog ? 'dialog' : undefined"
    :aria-modal="isDialog ? 'true' : undefined"
    :aria-label="isDialog ? title : undefined"
  >
    <div
      class="absolute inset-0 bg-ink/35 print:hidden"
      @click="onBackdrop()"
    />
    <div
      v-if="isModal"
      class="sd-print-wrap pointer-events-none absolute inset-0 flex items-center justify-center p-2 sm:p-4 print:static print:block print:p-0"
    >
      <div
        class="sd-print-surface pointer-events-auto flex max-h-[92vh] w-[min(1600px,97vw)] flex-col overflow-hidden rounded-[14px] bg-panel shadow-[0_20px_52px_rgba(15,35,34,0.18),0_0_0_1px_rgba(15,35,34,0.07)] print:max-h-none print:w-full print:overflow-visible print:rounded-none print:shadow-none"
        :class="panelClass"
      >
        <div
          v-if="!hideHeader"
          class="flex items-start justify-between border-b border-line px-6 pb-3 pt-5 print:hidden"
        >
          <div>
            <div class="text-[21px] font-bold text-ink">
              {{ title }}
            </div>
            <div
              v-if="$slots.subtitle"
              class="mt-1 text-[12.5px] text-ink-3"
            >
              <slot name="subtitle" />
            </div>
          </div>
          <button
            type="button"
            class="icon-btn"
            @click="attemptClose()"
          >
            <X class="h-[18px] w-[18px]" />
          </button>
        </div>
        <slot :attempt-close="attemptClose" />
      </div>
    </div>
    <div
      v-else
      class="flex max-w-[calc(100vw-2rem)] flex-col bg-panel"
      :class="[
        isDialog
          ? 'relative max-h-[calc(100vh-2rem)] rounded-[14px] border border-line shadow-[0_20px_60px_rgba(0,0,0,.22)]'
          : 'absolute bottom-0 right-0 top-0 shadow-[0_0_40px_rgba(0,0,0,.18)]',
        panelClass,
      ]"
      :style="{ width }"
    >
      <div
        v-if="!hideHeader"
        class="flex items-start justify-between px-8 pb-3 pt-6"
      >
        <div>
          <div class="text-[21px] font-bold text-ink">
            {{ title }}
          </div>
          <div
            v-if="$slots.subtitle"
            class="mt-1 text-[12.5px] text-ink-3"
          >
            <slot name="subtitle" />
          </div>
        </div>
        <button
          class="icon-btn"
          @click="attemptClose()"
        >
          <X class="h-[18px] w-[18px]" />
        </button>
      </div>
      <!-- 内容区自滚 (2026-11-05 抽屉滚动刀): 滚动收进插槽区, 标题/底钮恒定 —— 原整板 overflow
           会把标题与 footer 一起滚走 (走查 Q8: 权限配置滚到底才见保存)。min-h-0 是 flex 列内滚的
           必要件 (缺了 flex-1 的 auto 最小高度会撑开整板)。 -->
      <div class="min-h-0 flex-1 overflow-y-auto px-8 pb-6">
        <slot :attempt-close="attemptClose" />
      </div>
      <div
        v-if="$slots.footer"
        class="border-t border-line px-8 py-4"
      >
        <slot name="footer" />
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
