<script setup lang="ts">
// 手写签名板 — canvas 指针事件绘制, 抬起即导出 PNG data URL 经 v-model 回传。
// (2026-11-05 员工门户并入刀, 自仓根 portal/src/components/SignaturePad.vue 平移)
// 只认指针事件 (鼠标/触屏/触控笔同路); 只读态直接展示已提交的签名图。
import { onMounted, shallowRef } from 'vue'

const props = defineProps<{ readonly?: boolean }>()
const model = defineModel<string>({ default: '' })

const canvas = shallowRef<HTMLCanvasElement | null>(null)
let ctx: CanvasRenderingContext2D | null = null
let drawing = false

onMounted(() => {
  const c = canvas.value
  if (!c) return
  const width = c.clientWidth || 560
  const ratio = window.devicePixelRatio || 1
  c.width = Math.round(width * ratio)
  c.height = Math.round(180 * ratio)
  const context = c.getContext('2d')
  if (!context) return
  context.scale(ratio, ratio)
  context.lineWidth = 2
  context.lineCap = 'round'
  context.lineJoin = 'round'
  // 笔画色取设计令牌, 避免另立色值 (令牌缺失时吃画布默认前景色, 不写裸 hex)
  context.strokeStyle = getComputedStyle(document.documentElement)
    .getPropertyValue('--color-ink')
    .trim()
  ctx = context
})

function pointOf(e: PointerEvent): { x: number; y: number } {
  const c = canvas.value
  if (!c) return { x: 0, y: 0 }
  const rect = c.getBoundingClientRect()
  return { x: e.clientX - rect.left, y: e.clientY - rect.top }
}

function onDown(e: PointerEvent): void {
  const c = canvas.value
  if (props.readonly || !ctx || !c) return
  drawing = true
  c.setPointerCapture(e.pointerId)
  const p = pointOf(e)
  ctx.beginPath()
  ctx.moveTo(p.x, p.y)
}

function onMove(e: PointerEvent): void {
  if (!drawing || !ctx) return
  const p = pointOf(e)
  ctx.lineTo(p.x, p.y)
  ctx.stroke()
}

function onUp(e: PointerEvent): void {
  if (!drawing) return
  drawing = false
  const c = canvas.value
  if (c && c.hasPointerCapture(e.pointerId)) c.releasePointerCapture(e.pointerId)
  model.value = c ? c.toDataURL('image/png') : ''
}

function clear(): void {
  const c = canvas.value
  if (!c || !ctx) return
  ctx.clearRect(0, 0, c.width, c.height)
  model.value = ''
}
</script>

<template>
  <div>
    <img
      v-if="readonly && model"
      class="sign-img"
      :src="model"
      alt="手写签名"
    >
    <template v-else>
      <canvas
        ref="canvas"
        class="sign-pad"
        data-test="sign-pad"
        @pointerdown.prevent="onDown"
        @pointermove.prevent="onMove"
        @pointerup.prevent="onUp"
        @pointerleave="onUp"
        @pointercancel="onUp"
      />
      <div class="mt-1.5 flex items-center gap-2.5">
        <span
          v-if="readonly"
          class="text-[12.5px] text-ink-3"
        >未签名</span>
        <template v-else>
          <span class="text-[12.5px] text-ink-3">用手指或鼠标在框内拖动签名</span>
          <button
            class="btn sm"
            type="button"
            @click="clear"
          >
            重签
          </button>
        </template>
      </div>
    </template>
  </div>
</template>

<style scoped>
.sign-pad {
  width: 100%;
  height: 180px;
  border: 1px dashed var(--color-line-2, var(--color-line));
  border-radius: var(--radius, 9px);
  background: var(--color-bg);
  touch-action: none;
  cursor: crosshair;
  display: block;
}
.sign-img {
  max-height: 150px;
  max-width: 100%;
  border: 1px dashed var(--color-line-2, var(--color-line));
  border-radius: var(--radius, 9px);
  background: var(--color-bg);
}
</style>
