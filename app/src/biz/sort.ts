import { computed, shallowRef } from "vue";
import type { ComputedRef, ShallowRef } from "vue";

/** 列表排序（App 本地口径）：列表接口全量拉取、前端分页，排序也在前端做，服务端不动。
 *  取值口径：日期用后端下发的时间文本（yyyy-MM-dd[ HH:mm]，字典序即时间序）、金额可能是
 *  后端 BigDecimal 序列化的数字文本（"1000.00"），按数值比而非字典序；
 *  空值恒沉底（不随升降序翻到前面），同值保持原始相对顺序（稳定排序）。 */
export interface SortField<T> {
  key: string;
  label: string;
  get: (row: T) => string | number;
  /** 首次点选该字段时的默认方向，缺省 true=降序 */
  desc?: boolean;
}

export interface SortState {
  key: string;
  desc: boolean;
}

/** SortBar 展示用选项（只需要键与文案，取键函数留在页面） */
export interface SortOption {
  key: string;
  label: string;
  desc?: boolean;
}

function isBlank(v: string | number): boolean {
  return v === "" || (typeof v === "number" && !Number.isFinite(v));
}

/** 数字文本按数值认（后端金额常量序列化为 "1000.00"；纯文本如日期/名称不命中） */
const NUMERIC_TEXT = /^-?\d+(?:\.\d+)?$/;
function numericOf(v: string | number): number | null {
  if (typeof v === "number") return Number.isFinite(v) ? v : null;
  return NUMERIC_TEXT.test(v.trim()) ? Number(v) : null;
}

export function sortRows<T>(rows: readonly T[], fields: readonly SortField<T>[], state: SortState): T[] {
  const field = fields.find((f) => f.key === state.key);
  if (field == null) return [...rows];
  const dir = state.desc ? -1 : 1;
  return rows
    .map((row, index) => ({ row, index, value: field.get(row) }))
    .sort((a, b) => {
      const aBlank = isBlank(a.value);
      const bBlank = isBlank(b.value);
      if (aBlank || bBlank) return aBlank === bBlank ? a.index - b.index : aBlank ? 1 : -1;
      const an = numericOf(a.value);
      const bn = numericOf(b.value);
      const cmp =
        an !== null && bn !== null
          ? an - bn
          : String(a.value).localeCompare(String(b.value), "zh");
      return cmp === 0 ? a.index - b.index : cmp * dir;
    })
    .map((item) => item.row);
}

/** 页面接线：state 直接给 ListScreen 的 v-model:sort，sorted 进筛选后的分页管道。 */
export function useSorting<T>(
  rows: () => T[],
  fields: readonly SortField<T>[],
  initial: SortState,
): { state: ShallowRef<SortState>; sorted: ComputedRef<T[]> } {
  const state = shallowRef<SortState>({ key: initial.key, desc: initial.desc });
  const sorted = computed(() => sortRows(rows(), fields, state.value));
  return { state, sorted };
}
