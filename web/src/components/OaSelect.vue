<script lang="ts">
let nextOaSelectPopId = 0
</script>

<script setup lang="ts">
// 通用单选下拉 (2026-11-05 统一刀): DictSearchSelect 升级更名 —— 静态固定值与远程数据源合一,
// 值/标签分离 (options 收 string | {v,t}); 空值槽 (options 给 {v:'',t} 即「请选择」语义, 选中后原样回空串)。
// 2026-11-07 体验统一刀: 打字搜索定为唯一基线 (searchable 开关退役, 守卫 tests/oa-select-unify.test.ts
// 禁 :searchable 回潮); 「全部」不再作为选项出现 (词面搬占位, 清空走 ❌ 钮); 选值后 ❌ 一键回空不开面板。
// 双件同壳: 弹层 .oa-pop/.oa-opt/.oa-empty 单源住 main.css, MultiSelect (多选) 同壳同观感;
// 尺寸两档 size: md=36px 页面档 (筛选条与表单, 与搜索框/输入框 h-9 同高) / sm=34px 紧凑档 (分页器、
// 面板行内小选择器)。2026-11-06 筛选条等高刀: 筛选条统一 36px, 与搜索框同排的必须 md (守卫
// tests/filter-bar-height.test.ts); 缺省仍是 sm (不动既有紧凑用点), 外部 h-8/h-9 类照常可再覆盖。
// 「候选只能来自 options、打出来的字不会变成一个值」纪律与多选兄弟一致 (biz/selectSearch 同源):
// 手打的串不落 v-model, 没选就还是原值 —— 单据里存的是数据键, 错一个字就对不上任何主数据。
// 输入框只承担搜索, 提交值只来自点选。
import { computed, nextTick, ref, shallowRef, useAttrs } from 'vue'
import { ChevronDown, GitBranch, Search, User, X } from 'lucide-vue-next'
import { filterOptions } from '@/biz/selectSearch'
import { useViewportPopover } from '@/composables/useViewportPopover'

const TAIL_ICONS = {
  chevron: ChevronDown,
  search: Search,
  tree: GitBranch,
  user: User,
} as const

const popId = `oas-pop-${++nextOaSelectPopId}`

const props = withDefaults(defineProps<{
  options?: (string | { v: string, t: string })[]
  placeholder?: string
  disabled?: boolean
  /** md=36px 页面档 (筛选条/表单) / sm=34px 紧凑档 (分页器/行内) */
  size?: 'sm' | 'md'
  /** 可选尾部语义图标 (ADR 0023): 默认下拉箭头, search=实体检索 / tree=树 / user=选人 */
  icon?: keyof typeof TAIL_ICONS
  /** 形态② quickAdd: 弹层底部「+ 新增「<当前输入>」」项; act 由调用方注入 (写字典/权限/回执归它,
   *  组件只管入口与忙态)。成功后清空输入并留面板, 调用方负责把新值加进 options 或直接 pick。 */
  quickAdd?: { text?: string, act: (q: string) => Promise<void> }
}>(), {
  options: () => [],
  placeholder: '请选择',
  disabled: false,
  size: 'sm',
  icon: 'chevron',
  quickAdd: undefined,
})

const tailIcon = computed(() => TAIL_ICONS[props.icon])

const picked = defineModel<string>({ default: '' })

const opts = computed(() => props.options.map((o) => (typeof o === 'string' ? { v: o, t: o } : o)))
/* v → 标签词面 (组件 props 选项的回显回退, 无状态机语义; 名字避开 A3 保留词 labelOf) */
const labelTextOf = (v: string): string => opts.value.find((o) => o.v === v)?.t || v

const q = ref('')
const open = ref(false)
const idx = ref(0)
/* 输入法组词态: 组词期 v-model 不落 q, 退格分支只看 q==='' 会误清已选 (与 MultiSelect 同款) */
const composing = shallowRef(false)
const inp = ref<HTMLInputElement | null>(null)
const shell = ref<HTMLElement | null>(null)
const popRef = ref<HTMLElement | null>(null)
/* 弹层脱离裁剪容器 Teleport 到 body + fixed 视口定位，底部空间不足自动上翻 (ADR 0028) */
const { up, style: popStyle, containsTarget: inPopover } = useViewportPopover(
  () => shell.value,
  open,
  { popoverEl: () => popRef.value, estimatedHeight: () => 248, matchWidth: true, maxHeight: 240 },
)

const shown = computed(() => filterOptions(opts.value.map((o) => ({ label: o.t, value: o.v })), q.value))

/* picked='' 既可能是「未选」也可能是显式选了空值槽 (options 给 {v:'',t} 的一族) —— 有空值槽时按
   它的词面显示, 比 placeholder 更说真话 (岗位联动角色「清空映射」即此用法; 「全部」词面已退役
   进 placeholder, 守卫 tests/oa-select-unify.test.ts) */
const blankText = computed(() => opts.value.find((o) => o.v === '')?.t ?? props.placeholder)

/* 壳宽缺省 160px (2026-11-18 刀2: canvas 量最长词面退役 —— 宽度不再随词面跳变); 消费方显式给了
   宽度类 (iw-* / w-*) 就让位, 不落缺省类, 免 scoped 选择器压过它的 utility */
const attrs = useAttrs()
const hasWidthClass = computed(() => typeof attrs.class === 'string'
  && attrs.class.split(/\s+/).some((c) => c.startsWith('w-') || c.startsWith('iw-')))

function pick(v: string): void {
  picked.value = v
  q.value = ''
  open.value = false
  idx.value = 0
  nextTick(() => inp.value?.blur())
}
/* ❌ 清空 (2026-11-07): 有值才出, 点它回空且不开面板 (面板开着就留着, 顺手换选);
   stop 双闸: mousedown 免抢焦起关闭计时, click 免落壳开合逻辑 */
function clearSel(): void {
  picked.value = ''
  q.value = ''
}
/* 组词结束: 按输入框落字文本回写 q 并复位高亮 (MultiSelect 同款) */
function onCompositionEnd(e: CompositionEvent): void {
  composing.value = false
  idx.value = 0
  q.value = (e.target as HTMLInputElement).value
  open.value = true
}
function onKey(e: KeyboardEvent): void {
  // 组词期间所有键盘命令让给输入法 (退格只删拼音不清已选, 回车只落候选不选值);
  // e.isComposing 与 composing 双保险
  if (composing.value || e.isComposing) return
  if (e.key === 'Backspace' && q.value === '' && picked.value !== '') {
    // 退格清空 (2026-11-16 三轮定案 7): 对齐多选 chips 手感 —— 无输入时退格 = 回空
    e.preventDefault()
    clearSel()
    return
  }
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    open.value = true
    idx.value = Math.min(idx.value + 1, shown.value.length - 1)
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    idx.value = Math.max(idx.value - 1, 0)
  } else if (e.key === 'Enter') {
    e.preventDefault()
    const o = shown.value[idx.value]
    if (o) pick(o.value)
  } else if (e.key === 'Escape') {
    open.value = false
  }
}
function focusBox(): void {
  if (props.disabled) return
  open.value = true
  inp.value?.focus()
}
/* 父组件校验失败聚焦首错用 (T1 toast 样板, 照原生 input 的 ref.focus() 同位) */
defineExpose({ focus: focusBox })
/* 失焦晚一拍再关：点候选是 mousedown 先到，关早了那一下点不中 (MultiSelect 同款)。
   计时器可撤: 120ms 内焦点回来 (连点/选完立刻再点) 就作废, 否则到点会把刚展开的面板收掉 */
let closeTimer: ReturnType<typeof setTimeout> | undefined
function cancelClose(): void {
  clearTimeout(closeTimer)
  closeTimer = undefined
}
function onFocus(): void {
  cancelClose()
  open.value = true
}
function onBlur(): void {
  cancelClose()
  closeTimer = setTimeout(() => {
    closeTimer = undefined
    open.value = false
    q.value = ''
  }, 120)
}
/* 连点闪退 (2026-11-06 财务看板口径下拉): 壳上按下抢默认动作 (内框失焦 → 起关闭计时), 随后 click
   重新展开, 计时到点又收掉。壳上按下一律不抢焦点, 打字框本身放行 (光标定位) */
function onShellDown(e: MouseEvent): void {
  if (!props.disabled && e.target !== inp.value) e.preventDefault()
}
/* 点壳 = 开合切换 (原生 select 手感); 点打字框只开不关 (正在搜); 弹层里的点击不算 (候选走 mousedown) */
function onShellClick(e: Event): void {
  if (props.disabled) return
  const t = e.target as Element | null
  if (t?.closest('.oa-pop') || inPopover(t)) return
  if (open.value && t !== inp.value) {
    open.value = false
    q.value = ''
    return
  }
  focusBox()
}

/* quickAdd (样式统一 刀1): 弹层底部新增项, 只在有打字且没命中现有选项时出 ——
   已有同名项时「新增」是误触入口。忙态期间禁用防重复提交; 成功后清空输入留面板。 */
const adding = ref(false)
const canQuickAdd = computed(() => props.quickAdd !== undefined && q.value.trim() !== '')
async function doQuickAdd(): Promise<void> {
  const act = props.quickAdd?.act
  if (!act || adding.value) return
  adding.value = true
  try {
    await act(q.value.trim())
    q.value = ''
    idx.value = 0
  } finally {
    adding.value = false
  }
}
</script>

<template>
  <div
    ref="shell"
    class="oas"
    :class="[size === 'md' ? 'oas-md' : 'oas-sm', { on: open, dis: disabled, up, 'oas-w': !hasWidthClass }]"
    :aria-controls="popId"
    @mousedown="onShellDown"
    @click="onShellClick"
  >
    <span
      v-if="picked !== ''"
      class="oas-cur"
    >{{ labelTextOf(picked) }}</span>
    <input
      v-if="!disabled"
      ref="inp"
      v-model="q"
      class="oas-inp"
      autocomplete="off"
      spellcheck="false"
      :placeholder="picked === '' ? blankText : ''"
      @focus="onFocus"
      @blur="onBlur"
      @input="open = true; idx = 0"
      @compositionstart="composing = true"
      @compositionend="onCompositionEnd"
      @keydown="onKey"
    >
    <!-- 空值词面兜底 (禁用态): 输入框不渲染, placeholder 跟着不可见, 词面走这支独立渲染 -->
    <span
      v-if="picked === '' && disabled"
      class="oas-none"
    >
      {{ blankText }}
    </span>
    <component
      :is="tailIcon"
      class="oas-chev"
      :class="{ flip: open && props.icon === 'chevron' }"
      aria-hidden="true"
    />
    <!-- ❌ 清空: 选了值才出 (箭头右侧贴边), 不开面板直接回空; 禁用态不出 -->
    <button
      v-if="picked !== '' && !disabled"
      class="oas-x"
      type="button"
      aria-label="清空"
      @mousedown.stop.prevent="clearSel"
      @click.stop.prevent="clearSel"
    >
      <X class="h-3 w-3" />
    </button>
    <Teleport to="body">
      <div
        v-if="open && !disabled"
        :id="popId"
        ref="popRef"
        class="oa-pop oa-pop-fixed"
        :class="{ up }"
        :style="popStyle"
        role="listbox"
        @mousedown.prevent
      >
        <div
          v-for="(o, i) in shown"
          :key="o.value"
          class="oa-opt"
          :class="{ cur: i === idx, sel: o.value === picked }"
          role="option"
          @mousedown.prevent="pick(o.value)"
          @mouseenter="idx = i"
        >
          {{ o.label }}
        </div>
        <div
          v-if="!shown.length"
          class="oa-empty"
        >
          {{ opts.length ? '无匹配项' : '暂无可选项' }}
        </div>
        <!-- quickAdd: 只有打了字才有新增入口; mousedown.prevent 保住输入框焦点 -->
        <div
          v-if="canQuickAdd"
          class="oa-opt oa-add"
          :class="{ dis: adding }"
          role="button"
          @mousedown.prevent="void doQuickAdd()"
        >
          {{ adding ? '新增中…' : `${props.quickAdd?.text ?? '+ 新增'}「${q.trim()}」` }}
        </div>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
/* 外框壳: 尺寸两档 (弹层/选项样式在 main.css .oa-pop 族单源, 这里只管框) */
.oas {
  position: relative;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 3px 10px;
  border: 1px solid var(--color-line-2);
  border-radius: 9px;
  background: var(--color-bg);
  /* 触发区一律小手 (2026-11-07 统一: 原两档光标分裂, 见财务看板月份/口径), 打字区保文本光标 */
  cursor: pointer;
}
/* 缺省壳宽 160px (2026-11-18 刀2): 无显式宽度类才挂; 消费方 w-* / iw-* 由模板条件让位 */
.oas-w {
  width: 160px;
}
.oas-sm {
  min-height: 34px;
}
.oas-md {
  min-height: 36px;
}
.oas.on {
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px var(--color-accent-soft);
}
.oas.dis {
  background: var(--color-panel-2);
  cursor: default;
}
.oas-cur {
  min-width: 0;
  flex: 0 1 auto;
  font-size: 12.5px;
  color: var(--color-ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
/* 打字条 (2026-11-07 收敛): 40px 定宽条改弹性回缩 —— 选值后词面占主, 宽容器下不再把词面硬裁在 120px;
   展开态保留 24px 最小打字缝, 窄框里长词面自动省略号让位 */
.oas-inp {
  flex: 1 1 0%;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  font: inherit;
  font-size: 12.5px;
  color: var(--color-ink);
  cursor: text;
  padding: 2px 0;
}
.oas.on .oas-inp {
  min-width: 24px;
}
.oas-none {
  flex: 1 1 0%;
  min-width: 0;
  font-size: 12.5px;
  color: var(--color-ink-3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
/* 下拉箭头: 「这是下拉」的视觉暗示 (2026-11-05 全仓统一刀补回 —— 换装 OaSelect 丢 OS 箭头的回归,
   财务看板粒度/口径只剩文字躺边框里)。始终钉框内右缘 (margin-left:auto), 展开旋转 180°;
   点穿到壳上不抢焦点。 */
.oas-chev {
  flex: none;
  margin-left: auto;
  width: 14px;
  height: 14px;
  color: var(--color-ink-3);
  transition: transform 0.15s;
  pointer-events: none;
}
.oas-chev.flip {
  transform: rotate(180deg);
}
/* ❌ 清空钮: 贴框内右缘 (箭头之后), 悬停加深; 不抢焦点不冒泡 (mousedown/click 双 stop 已在模板) */
.oas-x {
  flex: none;
  display: grid;
  place-items: center;
  width: 16px;
  height: 16px;
  border-radius: 5px;
  color: var(--color-ink-3);
  transition: color 0.15s, background-color 0.15s;
  cursor: pointer;
}
.oas-x:hover {
  color: var(--color-ink);
  background: var(--color-panel-2);
}
/* quickAdd 底部新增项: 与候选区分隔 (虚线 + accent 强调), 忙态灰字不可点 */
.oa-add {
  margin-top: 3px;
  padding-top: 7px;
  border-top: 1px dashed var(--color-line);
  color: var(--color-accent);
  font-weight: 700;
}
.oa-add.dis {
  color: var(--color-ink-3);
  cursor: default;
}
</style>
