// @vitest-environment jsdom
// useDragSort 语义单测 (拖拽排序刀 2026-11-16 §3.1 例子表): 手势面直驱, 不挂组件 ——
// 行 rect 全 mock 成 40px 高竖排 (行顶 0/40/80, 中点 20/60/100), 指针 y 落在中点之间即决定落位槽。
// 契约: 松手回调 onDrop(from, to), to = 取走被拖行后插入的下标; 原地松手不回调; 非左键不起拖;
// 松手/作用域销毁后 window 监听摘除 (拖到一半卸载不留钩子)。
// start 按组件用法绑在行内手柄的 pointerdown 上 (e.currentTarget 即手柄)。
import { describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import type { EffectScope } from 'vue'
import { useDragSort } from '@/composables/useDragSort'

type Sort = ReturnType<typeof useDragSort>
type Spy = ReturnType<typeof vi.fn>

let host: HTMLDivElement
let scope: EffectScope | null = null

/** 挂 n 个可拖行 (行高 40 竖排, 行内一个手柄钮已绑 start), 回手柄数组 */
function mountRows(n: number, sort: Sort): HTMLButtonElement[] {
  host = document.createElement('div')
  document.body.appendChild(host)
  const handles: HTMLButtonElement[] = []
  for (let i = 0; i < n; i++) {
    const row = document.createElement('div')
    row.setAttribute('data-drag-row', '')
    row.getBoundingClientRect = () => new DOMRect(0, i * 40, 200, 40)
    const handle = document.createElement('button')
    handle.addEventListener('pointerdown', sort.start)
    row.appendChild(handle)
    host.appendChild(row)
    handles.push(handle)
  }
  return handles
}

function mountSort(): { sort: Sort; onDrop: Spy } {
  const onDrop = vi.fn()
  scope = effectScope()
  const sort = scope.run(() => useDragSort(onDrop))!
  return { sort, onDrop }
}

const down = (handle: HTMLElement, button = 0): void => {
  handle.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, button }))
}
const moveTo = (y: number): void => {
  window.dispatchEvent(new PointerEvent('pointermove', { clientY: y }))
}
/** 移到 y 再在 y 松手 (落位槽按松手点算) */
const dragTo = (y: number): void => {
  moveTo(y)
  window.dispatchEvent(new PointerEvent('pointerup', { clientY: y }))
}

function cleanup(): void {
  scope?.stop()
  scope = null
  host?.remove()
}

describe('useDragSort', () => {
  it('拖起首行原地松手: 不回调 (顺序不变)', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[0]!)
    dragTo(10)
    expect(onDrop).not.toHaveBeenCalled()
    cleanup()
  })

  it('首行拖到第 1 行中点之下、第 2 行中点之上: onDrop(0, 1)', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[0]!)
    dragTo(70)
    expect(onDrop).toHaveBeenCalledOnce()
    expect(onDrop).toHaveBeenCalledWith(0, 1)
    cleanup()
  })

  it('首行拖到末行中点之下: onDrop(0, 2) (末位 = count-1)', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[0]!)
    dragTo(200)
    expect(onDrop).toHaveBeenCalledOnce()
    expect(onDrop).toHaveBeenCalledWith(0, 2)
    cleanup()
  })

  it('末行拖到首行中点之上: onDrop(2, 0)', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[2]!)
    dragTo(10)
    expect(onDrop).toHaveBeenCalledOnce()
    expect(onDrop).toHaveBeenCalledWith(2, 0)
    cleanup()
  })

  it('非左键 (button=2) 不起拖', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[0]!, 2)
    dragTo(200)
    expect(onDrop).not.toHaveBeenCalled()
    cleanup()
  })

  it('松手后 window 监听摘除: 再松手不回调', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[0]!)
    dragTo(200)
    expect(onDrop).toHaveBeenCalledOnce()
    dragTo(10)
    expect(onDrop).toHaveBeenCalledOnce()
    cleanup()
  })

  it('拖到一半作用域销毁 (组件卸载): 监听摘除, 松手不回调', () => {
    const { sort, onDrop } = mountSort()
    down(mountRows(3, sort)[0]!)
    scope?.stop()
    scope = null
    dragTo(200)
    expect(onDrop).not.toHaveBeenCalled()
    host.remove()
  })

  it('手柄不在可拖行内: 不起拖', () => {
    const { sort, onDrop } = mountSort()
    mountRows(1, sort)
    const outsider = document.createElement('button')
    document.body.appendChild(outsider)
    down(outsider)
    dragTo(200)
    expect(onDrop).not.toHaveBeenCalled()
    outsider.remove()
    cleanup()
  })

  it('上一手势的 pointerup 丢了 (拖出窗口): 下次 pointerdown 作废旧拖, 新手势按自己的 from 算', () => {
    const { sort, onDrop } = mountSort()
    const handles = mountRows(3, sort)
    down(handles[0]!)
    // 没收到 pointerup 就按了第 3 行手柄: 旧拖 (from=0) 作废, 新手势 from=2
    down(handles[2]!)
    dragTo(10)
    // 旧拖若还活着, to 也是 0 = 原地 → 不回调; 只有新手势成立才会报 (2, 0)
    expect(onDrop).toHaveBeenCalledOnce()
    expect(onDrop).toHaveBeenCalledWith(2, 0)
    cleanup()
  })

  it('拖出窗口后迟到的 pointerup 不按无关坐标提交', () => {
    const { sort, onDrop } = mountSort()
    const handles = mountRows(3, sort)
    down(handles[0]!)
    // 丢掉本次 up, 直接点一个普通按钮 (该处纵坐标若被当作落点 = 末位)
    const btn = document.createElement('button')
    document.body.appendChild(btn)
    btn.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, button: 0 }))
    btn.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, button: 0, clientY: 200 }))
    expect(onDrop).not.toHaveBeenCalled()
    btn.remove()
    cleanup()
  })

  it('只认同一父容器的平铺行 (行内嵌套的 data-drag-row 不混入落位槽)', () => {
    const { sort, onDrop } = mountSort()
    const handles = mountRows(2, sort)
    // 嵌套行: 挂在第 1 行内部, 若实现退回全局 querySelectorAll 会把它算成一个槽
    const nested = document.createElement('div')
    nested.setAttribute('data-drag-row', '')
    nested.getBoundingClientRect = () => new DOMRect(0, 0, 200, 400)
    handles[1]!.parentElement!.appendChild(nested)
    down(handles[0]!)
    dragTo(200)
    // 同级只有两条行 (中点 20/60) → 末位 = 1
    expect(onDrop).toHaveBeenCalledOnce()
    expect(onDrop).toHaveBeenCalledWith(0, 1)
    cleanup()
  })
})
