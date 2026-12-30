// 平铺列表指针拖拽排序 (拖拽排序刀 2026-11-16, 两处复用: 审批表单画布 / 计薪模板已选列):
// 手柄 @pointerdown="start", 行元素挂 data-drag-row —— 同一父容器内的平铺兄弟即同一列表。
// 指针纵坐标越过某行竖向中点即算一个落位槽; 松手回调 onDrop(from, to), to = 取走被拖行后的插入下标
// (原地松手 to === from, 不回调)。不做键盘替代 (内部 admin), 不做拖中自动滚动与插入指示线。
// shortcut: 无插入指示线/自动滚动, 列表长过一屏或非 admin 用时补。
import { onScopeDispose } from 'vue'

interface DragSort {
  /** 手柄 pointerdown 直挂: 只认左键; 落在 [data-drag-row] 之外时自然不起拖 */
  start: (e: PointerEvent) => void
}

export function useDragSort(onDrop: (from: number, to: number) => void): DragSort {
  let dragged: HTMLElement | null = null
  /** 被拖行以外的行 (落位槽按它们的中点算; 拖中不改序, 松手才提交) */
  let others: HTMLElement[] = []
  let fromIndex = -1

  /** 落位槽 = 中点在被拖行之上的行数 (0..others.length) */
  function slotAt(y: number): number {
    let n = 0
    for (const row of others) {
      const r = row.getBoundingClientRect()
      if (y > r.top + r.height / 2) n++
    }
    return n
  }

  function finish(e: PointerEvent): void {
    const from = fromIndex
    const to = slotAt(e.clientY)
    teardown()
    if (from >= 0 && to !== from) onDrop(from, to)
  }

  function teardown(): void {
    window.removeEventListener('pointerdown', teardown, true)
    window.removeEventListener('pointerup', finish)
    window.removeEventListener('pointercancel', teardown)
    if (dragged) dragged.style.opacity = ''
    dragged = null
    others = []
    fromIndex = -1
  }

  function start(e: PointerEvent): void {
    if (e.button !== 0) return
    const row = (e.currentTarget as HTMLElement | null)?.closest<HTMLElement>('[data-drag-row]') ?? null
    const parent = row?.parentElement ?? null
    if (!row || !parent) return
    const rows = [...parent.querySelectorAll<HTMLElement>(':scope > [data-drag-row]')]
    const from = rows.indexOf(row)
    if (from < 0) return
    dragged = row
    fromIndex = from
    others = rows.filter((r) => r !== row)
    // 被拖行常驻原位 (松手才换序), 淡化给一个「正在拖它」的即时反馈
    row.style.opacity = '0.45'
    // 拖拽中再来一次 pointerdown = 上一手势的 up 丢了 (拖出窗口 / 松在菜单栏), 先作废再让它起新的;
    // 否则那声迟到的 up 会拿无关坐标提交一次落位 (静默翻 controlsFirst 落库)
    window.addEventListener('pointerdown', teardown, true)
    window.addEventListener('pointerup', finish)
    window.addEventListener('pointercancel', teardown)
  }

  // 拖到一半组件卸载: 摘监听, 不留悬空钩子
  onScopeDispose(teardown)

  return { start }
}
