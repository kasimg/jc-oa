<script setup lang="ts">
// 全局水印 (feature/web-watermark 拷问定稿): 登录人「姓名 账号 实时秒钟」一行平铺, 盖含弹窗在
// 内的整页但不挡操作; 主端 MainLayout 与门户 PortalLayout 同挂一个组件。
// 零依赖自研 (红线 B1/B2; 生态库皆 canvas 系, jsdom 钉测不了):
// - 平铺与防删守护取 el-watermark 精华: 旋转包络定平铺格 + MutationObserver 被删/被改自动恢复;
// - 内容进位图不进 DOM 取 watermark-js-plus 精华, 载体换 SVG data-URL (高分屏清晰, 测试可解码断言)。
import { onMounted, onUnmounted, ref } from 'vue'
import { nowStr } from '@/utils/format'

// A5: props 一律泛型形态; 只收身份两格, 字号/角度/间距是定值不预留参数 (G 章 YAGNI)
const props = defineProps<{ name?: string, account?: string }>()

// 开关 (拷问 Q5): VITE_WATERMARK=off 关 (本地开发/演示截图), 缺省开; setup 内现读, 测试可 vi.stubEnv
const enabled = import.meta.env.VITE_WATERMARK !== 'off'

// 样式定值 (拷问 Q7 默认档, 槽 1 实际效果出来后在此微调)
const FONT_SIZE = 14
const ROTATE = -25
const GAP_X = 48
const GAP_Y = 48
// 盖过一切浮层 (z-50 缺省档 / z-[60] 最高档, 见 Drawer.vue 顶注) 且不挡任何鼠标事件;
// 关键样式收成一条 cssText —— 守护只认这一串, 被改即整串原子写回
const LAYER_STYLE = 'position:fixed;inset:0;z-index:70;pointer-events:none;background-repeat:repeat;'

const host = ref<HTMLElement | null>(null)
let parent: Node | null = null
let guard: MutationObserver | null = null
let timer: number | undefined

/** 一行内容: 姓名 账号 时间 —— 时间到秒走 utils/format 单源 nowStr (红线 C7/E1) */
function line(): string {
  return [props.name, props.account, nowStr()].filter(Boolean).join(' ')
}

/** XML 转义用数字实体: 姓名/账号是用户数据, 不能裸拼进 SVG 标记 */
function escapeXml(s: string): string {
  return s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`)
}

/** 估宽: 全角字 1em、半角 0.6em, 放 10% 余量 —— 本方案没有 canvas 量宽, 估准即可防旋转裁角 */
function textWidth(s: string): number {
  let w = 0
  for (const ch of s) w += ch.charCodeAt(0) > 0xff ? FONT_SIZE : FONT_SIZE * 0.6
  return w * 1.1
}

/** 平铺格 SVG: 格子取旋转后包络 + 间距 (相邻格不相咬), 文字中心锚定; data-URL 里 var() 不解析,
 *  颜色由令牌 --color-watermark 运行时解析注入, 单源仍归 main.css (红线 C8/E2) */
function tile(text: string, color: string): string {
  const w = textWidth(text)
  const h = FONT_SIZE * 1.4
  const rad = (Math.abs(ROTATE) * Math.PI) / 180
  const tw = Math.ceil(w * Math.cos(rad) + h * Math.sin(rad) + GAP_X)
  const th = Math.ceil(w * Math.sin(rad) + h * Math.cos(rad) + GAP_Y)
  const cx = tw / 2
  const cy = th / 2
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${tw}" height="${th}"><text x="${cx}" y="${cy}" transform="rotate(${ROTATE} ${cx} ${cy})" text-anchor="middle" dominant-baseline="central" font-size="${FONT_SIZE}" font-family="-apple-system,'PingFang SC','Microsoft YaHei',sans-serif" fill="${color}">${escapeXml(text)}</text></svg>`
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`
}

/** 令牌现值; 缺失回退同一值 (jsdom 不吃 @theme, 钉测走的正是这条) */
function color(): string {
  return getComputedStyle(document.documentElement).getPropertyValue('--color-watermark').trim()
    || 'rgba(11, 15, 20, 0.05)'
}

/** 布防: 父节点盯「整层被删」, 本节点盯「样式被改」; 每秒重写样式前先撤防再布防, 不吃自己的枪 */
function arm(): void {
  const el = host.value
  const p = el?.parentNode
  if (!el || !p) return
  parent = p
  guard = new MutationObserver(restore)
  guard.observe(p, { childList: true })
  guard.observe(el, { attributes: true, attributeFilter: ['style'] })
}

function disarm(): void {
  guard?.disconnect()
  guard = null
}

/** 写层 = 撤防 → 整串样式重写 → 布防; 层已不在文档则不动 (回挂是 restore 的事) */
function apply(): void {
  const el = host.value
  if (!el || !el.isConnected) return
  disarm()
  el.style.cssText = LAYER_STYLE + `background-image:${tile(line(), color())};`
  arm()
}

/** 守护回劲: 被删回挂原父, 被改整串写回 */
function restore(): void {
  const el = host.value
  if (!el) return
  if (!el.isConnected && parent?.isConnected) parent.appendChild(el)
  apply()
}

onMounted(() => {
  apply()
  timer = window.setInterval(apply, 1000)
})

onUnmounted(() => {
  window.clearInterval(timer)
  disarm()
})
</script>

<template>
  <!-- 开关关 / 会话无身份 (姓名账号双空) 不渲染; 登录页本就不走这两个布局 (拷问 Q2) -->
  <div
    v-if="enabled && (name || account)"
    ref="host"
    aria-hidden="true"
  />
</template>
