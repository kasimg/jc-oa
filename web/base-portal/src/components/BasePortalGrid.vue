<script setup lang="ts" generic="T extends object">
// 全站统一公共网格组件（ADR 0031）：
// 除考勤看板月度大日历外，全站表格统一复用本组件。
// - 支持多级表头（buildHeaderRows）
// - 横向滚动 + 首尾粘性冻结列（bp-sticky-left / bp-sticky-right）
// - 可选底部「合计」尾行（tfoot）
// - 单元格仅用纯底色区分状态，严禁叠加格内状态标签/胶囊
import { computed } from 'vue'
import {
  buildHeaderRows,
  computeFooterTotals,
  getCellValue,
  getStickyClassAndStyle,
  resolveCellToneClass,
  type GridAlign,
  type GridColumn,
} from './gridModel'

const props = withDefaults(
  defineProps<{
    columns: readonly GridColumn<T>[]
    rows: readonly T[]
    rowKey: (row: T, index: number) => string | number
    showFooter?: boolean
    loading?: boolean
    emptyText?: string
  }>(),
  {
    showFooter: false,
    loading: false,
    emptyText: '当前筛选条件下暂无数据',
  },
)

const emit = defineEmits<{
  cellClick: [payload: { row: T; column: GridColumn<T>; value: unknown }]
}>()

const headerLayout = computed(() => buildHeaderRows(props.columns))
const footerCells = computed(() =>
  props.showFooter ? computeFooterTotals(headerLayout.value.leafColumns, props.rows) : [],
)

function alignClass(align: GridAlign | undefined): string {
  if (align === 'center') return 'text-center'
  if (align === 'right') return 'text-right'
  return 'text-left'
}

function headerLevelClass(idx: number): string {
  if (idx === 0) return 'bp-lvl-1'
  if (idx === 1) return 'bp-lvl-2'
  return 'bp-lvl-3'
}

function formatCellDisplay(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—'
  return String(value)
}

function cellClasses(row: T, col: GridColumn<T>): string[] {
  const value = getCellValue(row, col)
  const sticky = getStickyClassAndStyle(col)
  const tone = col.cellTone ? resolveCellToneClass(col.cellTone(row, value)) : ''
  const classes = [alignClass(col.align)]
  if (sticky.className) classes.push(sticky.className)
  if (tone) classes.push(tone)
  if (col.mono) classes.push('font-mono tabular-nums')
  return classes
}

function cellTitle(row: T, col: GridColumn<T>): string | undefined {
  if (!col.titleGetter) return undefined
  return col.titleGetter(row, getCellValue(row, col))
}

function onCellClick(row: T, col: GridColumn<T>): void {
  emit('cellClick', { row, column: col, value: getCellValue(row, col) })
}
</script>

<template>
  <div class="bp-grid-wrap">
    <table class="bp-grid-table">
      <thead>
        <tr
          v-for="(hRow, rIdx) in headerLayout.rows"
          :key="rIdx"
          :class="headerLevelClass(rIdx)"
        >
          <th
            v-for="cell in hRow"
            :key="`${rIdx}-${cell.key}`"
            :rowspan="cell.rowSpan"
            :colspan="cell.colSpan"
            :class="[alignClass(cell.align), getStickyClassAndStyle(cell).className]"
            :style="getStickyClassAndStyle(cell).style"
          >
            {{ cell.label }}
          </th>
        </tr>
      </thead>
      <tbody>
        <tr v-if="loading">
          <td
            :colspan="Math.max(1, headerLayout.leafColumns.length)"
            class="py-8 text-center text-ink-3"
          >
            正在加载数据…
          </td>
        </tr>
        <tr v-else-if="rows.length === 0">
          <td
            :colspan="Math.max(1, headerLayout.leafColumns.length)"
            class="py-8 text-center text-ink-3"
          >
            {{ emptyText }}
          </td>
        </tr>
        <template v-else>
          <tr
            v-for="(row, rIdx) in rows"
            :key="rowKey(row, rIdx)"
          >
            <td
              v-for="col in headerLayout.leafColumns"
              :key="col.key"
              :class="cellClasses(row, col)"
              :style="getStickyClassAndStyle(col).style"
              :title="cellTitle(row, col)"
              @click="onCellClick(row, col)"
            >
              <slot
                :name="`cell-${col.key}`"
                :row="row"
                :value="getCellValue(row, col)"
                :column="col"
              >
                {{ formatCellDisplay(getCellValue(row, col)) }}
              </slot>
            </td>
          </tr>
        </template>
      </tbody>
      <tfoot v-if="showFooter && rows.length > 0">
        <tr class="bp-grid-total-row">
          <td
            v-for="fc in footerCells"
            :key="fc.key"
            :class="[alignClass(fc.align), getStickyClassAndStyle(fc).className, fc.isTotalLabel ? 'text-ink' : 'font-mono tabular-nums']"
            :style="getStickyClassAndStyle(fc).style"
          >
            {{ fc.text }}
          </td>
        </tr>
      </tfoot>
    </table>
  </div>
</template>
