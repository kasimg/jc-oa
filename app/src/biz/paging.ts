import { computed, shallowRef } from "vue";
import type { ComputedRef } from "vue";

/** 列表「上拉加载更多」分页（客户端切片口径，与 web usePager 同：数据全量已在内存，接口无服务端分页）。
 *  rows 传 getter（页面过滤结果的 computed.value），切筛选后页面自行 reset 回第一页。 */
export function usePagedRows<T>(
  rows: () => T[],
  pageSize = 10,
): { visible: ComputedRef<T[]>; finished: ComputedRef<boolean>; loadMore: () => void; reset: () => void } {
  const count = shallowRef(pageSize);
  const visible = computed(() => rows().slice(0, count.value));
  const finished = computed(() => count.value >= rows().length);
  function loadMore(): void {
    if (!finished.value) count.value += pageSize;
  }
  function reset(): void {
    count.value = pageSize;
  }
  return { visible, finished, loadMore, reset };
}
