<script setup lang="ts">
// 表格分页条公共组件 — 原站 2026-09 新版表底样式（sync-ref-projects.png / sync-ref-flowrec-bottom.png）
// 左「共 N 条，第 x–y 条 · 每页 [20 ▾]」· 右「上一页 页码 下一页」；常驻显示（0 条也在）
// 页码窗口 = 首页 + 末页 + 当前页前后各一页，断开处插不可点省略号（2026-11-13 薪酬修毛病刀；
// 规则单源 = composables/usePager 的 pageSlots，替原「首 3 页 + 末页、缺页无省略号」照抄原站口径）
// 每页条数 = 无边框文字链下拉（列表优化刀 2026-11-12，替 2026-11-05 的 OaSelect 盒子 —— 嵌在
// 文字行里突兀且整条会被挤换行）；整条 nowrap 恒单行。档位 [10,20,50,100,200] 由本组件单源。
import { computed, watch } from 'vue'
import { ChevronDown } from 'lucide-vue-next'
import ActionMenu from '@/components/ActionMenu.vue'
import { useTableModuleTheme, type TableModuleColorProp } from '@/components/tableModuleTheme'
import { pageSlots } from '@/composables/usePager'

const props = withDefaults(defineProps<{
  total: number
  sizes?: number[]
  moduleColor?: TableModuleColorProp
  showResetColWidths?: boolean
}>(), { sizes: () => [10, 20, 50, 100, 200], moduleColor: undefined, showResetColWidths: false })

const emit = defineEmits<{
  resetColWidths: []
}>()

const { themeAttrs } = useTableModuleTheme(() => props.moduleColor)

const page = defineModel<number>('page', { default: 1 })
const pageSize = defineModel<number>('pageSize', { default: 10 })

const sizeItems = computed(() => props.sizes.map((s) => ({ key: String(s), label: String(s) })))
function onPageSize(key: string): void {
  pageSize.value = Number(key)
}

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / pageSize.value)))
const pageBtns = computed(() => pageSlots(totalPages.value, page.value))
const from = computed(() => (page.value - 1) * pageSize.value + 1)
const to = computed(() => Math.min(page.value * pageSize.value, props.total))

function go(p: number): void {
  page.value = Math.min(Math.max(1, p), totalPages.value)
}

watch(pageSize, () => { page.value = 1 }) // 换每页条数回第一页
</script>

<template>
  <div
    data-test="table-pager"
    class="table-pager flex items-center justify-between gap-2 whitespace-nowrap px-list-pad py-2 text-[12.5px] text-ink-3"
    v-bind="themeAttrs"
  >
    <div class="flex items-center">
      共 {{ total }} 条<template v-if="total">
        ，第 {{ from }}–{{ to }} 条
      </template>
      <span class="ml-1.5">· 每页</span>
      <ActionMenu
        class="ml-1"
        :items="sizeItems"
        @select="onPageSize"
      >
        <template #trigger="{ toggle }">
          <button
            type="button"
            class="pager-size"
            :aria-label="`每页 ${pageSize} 条，点选更改`"
            @click="toggle"
          >
            {{ pageSize }}
            <ChevronDown
              class="h-3 w-3"
              aria-hidden="true"
            />
          </button>
        </template>
      </ActionMenu>
    </div>
    <div class="flex items-center gap-1">
      <button
        v-if="showResetColWidths"
        type="button"
        data-test="reset-col-widths"
        class="pager-nav mr-1"
        @click="emit('resetColWidths')"
      >
        重置列宽
      </button>
      <button
        class="pager-nav"
        :disabled="page <= 1"
        @click="go(page - 1)"
      >
        上一页
      </button>
      <template
        v-for="(p, i) in pageBtns"
        :key="i"
      >
        <span
          v-if="p === '…'"
          class="pager-gap"
        >…</span>
        <button
          v-else
          class="pager-num"
          :class="{ cur: p === page }"
          @click="go(p)"
        >
          {{ p }}
        </button>
      </template>
      <button
        class="pager-nav"
        :disabled="page >= totalPages"
        @click="go(page + 1)"
      >
        下一页
      </button>
    </div>
  </div>
</template>

<style scoped>
/* scoped 样式里 @apply 需 @reference(本仓约定, 见 ProjPricingTab), 这里直接用设计令牌 */
.pager-nav,
.pager-num {
  cursor: pointer;
  color: var(--color-ink-3);
  border-radius: 9px;
  min-width: 26px;
  height: 26px;
  transition: color 0.15s, background 0.15s;
}
.pager-nav {
  padding: 0 6px;
}
.pager-num {
  padding: 0 8px;
}
.pager-nav:hover:not(:disabled),
.pager-num:hover {
  background: var(--color-panel-2);
  color: var(--color-ink);
}
.pager-nav:disabled {
  cursor: default;
  opacity: 0.6;
}
/* 原站 .pg.on 现行规则 = 浅蓝底蓝字(旧稿实心蓝已被后写规则覆盖, 见 original.css) */
.pager-num.cur {
  background: var(--color-accent-soft);
  color: var(--color-accent);
  font-weight: 600;
}
/* 断开处的省略号 (2026-11-13): 不可点、无 hover 底, 字号/颜色与页码一致但不占按钮宽度感 —— 窄于 pager-num 的
   padding, 与数字同排对齐 */
.pager-gap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 14px;
  height: 26px;
  color: var(--color-ink-3);
  user-select: none;
}
/* 每页条数文字链 (列表优化刀 2026-11-12): 无边框与分页条文字同族, hover 落浅底;
   图标为「这是下拉」暗示 (OaSelect 箭头同职责) */
.pager-size {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  cursor: pointer;
  padding: 0 6px;
  height: 26px;
  border-radius: 9px;
  color: var(--color-ink);
  font-weight: 600;
  transition: color 0.15s, background 0.15s;
}
.table-pager[data-module-color] {
  background: color-mix(in srgb, var(--tbl-mod) 5%, var(--color-bg));
  border-top: 1px solid color-mix(in srgb, var(--tbl-mod) 22%, var(--color-line));
}
.table-pager[data-module-color] .pager-nav,
.table-pager[data-module-color] .pager-num {
  border: 1px solid color-mix(in srgb, var(--tbl-mod) 22%, var(--color-line));
  border-radius: 6px;
  background: var(--color-bg);
  color: var(--color-ink-2);
}
.table-pager[data-module-color] .pager-nav:hover:not(:disabled),
.table-pager[data-module-color] .pager-num:hover:not(.cur) {
  border-color: color-mix(in srgb, var(--tbl-mod) 45%, var(--color-line-2));
  background: color-mix(in srgb, var(--tbl-mod) 8%, var(--color-bg));
  color: var(--color-ink);
}
.table-pager[data-module-color] .pager-num.cur {
  background: var(--tbl-mod);
  border-color: var(--tbl-mod);
  color: var(--color-on-accent);
  font-weight: 600;
}
.table-pager[data-module-color] .pager-size:hover {
  background: color-mix(in srgb, var(--tbl-mod) 10%, var(--color-bg));
}
.pager-size:hover {
  background: var(--color-panel-2);
}
</style>
