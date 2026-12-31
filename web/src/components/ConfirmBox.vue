<script setup lang="ts">
// 危险操作确认弹窗 — 照 SRC components/ConfirmBox.vue (原站通用件, F120 首用; F121/F122/F124 复用)
// 钦定样板 (仓根模板映射表引用): 确认类动作的唯一弹窗壳 —— 消费形态照 PayrollMonthlyPanel.vue
// (title/consequence/ok-text/busy 四键 + @ok 经 submitWithToast), 禁自造确认浮层。
// 与普通弹窗分开的一点: 多一句 consequence —— 一句话说清「点下去会发生什么、能不能撤」。
// 取消默认文案是「再想想」不是「取消」, 是刻意的: 危险操作的默认动作应该是退出去, 文案也该往那边引。
// 确认钮走 .btn.danger (红字红边, okVariant 可改 primary/plain); busy 期间锁钮; 错误等附加内容由默认 slot 给出。
// K3 扩参 (存量零感知): cancelText 传空串 = 不渲染取消钮 (单钮「知道了」纯提示形态, 照 Drawer 补参先例);
// okVariant 选确认钮色档, 缺省 danger 与既有消费方完全一致。
withDefaults(defineProps<{
  title: string
  consequence?: string
  okText?: string
  cancelText?: string
  busy?: boolean
  okVariant?: 'danger' | 'primary' | 'plain'
  zIndex?: string
}>(), { consequence: '', okText: '确认', cancelText: '再想想', okVariant: 'danger', zIndex: 'z-[var(--z-toast)]' })

const emit = defineEmits<{ close: []; ok: [] }>()
// plain = 素钮 (无修饰类)
const OK_CLS = { danger: 'danger', primary: 'primary', plain: '' } as const
</script>

<template>
  <div
    class="fixed inset-0 grid place-items-center"
    :class="zIndex"
    role="alertdialog"
    aria-modal="true"
  >
    <div
      class="absolute inset-0 bg-ink/35"
    />
    <div class="relative w-[440px] max-w-[92vw] rounded-[14px] border border-line bg-panel p-6 shadow-[0_20px_60px_rgba(0,0,0,.22)]">
      <div class="text-[15px] font-bold text-ink">
        {{ title }}
      </div>
      <div>
        <p
          v-if="consequence"
          class="mb-2 mt-3 text-[13px] leading-[1.8] text-ink-2"
        >
          {{ consequence }}
        </p>
        <slot />
      </div>
      <div class="mt-5 flex justify-end gap-2">
        <button
          v-if="cancelText"
          class="btn"
          @click="emit('close')"
        >
          {{ cancelText }}
        </button>
        <button
          class="btn"
          :class="OK_CLS[okVariant]"
          :disabled="busy"
          @click="emit('ok')"
        >
          {{ okText }}
        </button>
      </div>
    </div>
  </div>
</template>
