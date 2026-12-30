// 页面级动作槽桥接: 同一个路由页面实例内，PageHeader 与顶层页签行 (CenterTabs / PageTabs)
// 通过父组件实例弱引用配对，将页头动作 Teleport 到页签行最右侧，零侵入业务视图文件。
// 说明: WeakMap 仅存 Vue ComponentInternalInstance 到 DOM 锚点的弱引用（非跨组件共享业务状态，
// KeepAlive 下按页面实例隔离、卸载即自动回收，无法放入 src/data/）。
import { getCurrentInstance, onBeforeUnmount, shallowRef, watch, type ComponentInternalInstance, type Ref, type ShallowRef } from 'vue'

interface HostEntry {
  el: HTMLElement
  priority: number
  order: number
}

interface OwnerBucket {
  entries: Map<symbol, HostEntry>
  target: ShallowRef<HTMLElement | null>
  seq: number
}

const buckets = new WeakMap<ComponentInternalInstance, OwnerBucket>()

function getBucket(owner: ComponentInternalInstance | null | undefined): OwnerBucket | null {
  if (!owner) return null
  let bucket = buckets.get(owner)
  if (!bucket) {
    bucket = { entries: new Map(), target: shallowRef(null), seq: 0 }
    buckets.set(owner, bucket)
  }
  return bucket
}

function pickTopHost(bucket: OwnerBucket): HTMLElement | null {
  let best: HostEntry | null = null
  for (const entry of bucket.entries.values()) {
    if (!best || entry.priority > best.priority || (entry.priority === best.priority && entry.order < best.order)) {
      best = entry
    }
  }
  return best?.el ?? null
}

/** PageHeader 调用: 取当前页面实例下优先级最高的页签行动作宿主 (无页签页恒为 null) */
export function useTabActionTarget(): ShallowRef<HTMLElement | null> {
  const bucket = getBucket(getCurrentInstance()?.parent)
  return bucket ? bucket.target : shallowRef(null)
}

/** CenterTabs (priority=2) / PageTabs (priority=1) 调用: 注册页签行右侧动作容器 */
export function useTabActionHost(elRef: Ref<HTMLElement | null>, priority: number): void {
  const bucket = getBucket(getCurrentInstance()?.parent)
  if (!bucket) return
  const token = Symbol()
  const order = bucket.seq++

  const sync = (el: HTMLElement | null): void => {
    if (el) bucket.entries.set(token, { el, priority, order })
    else bucket.entries.delete(token)
    bucket.target.value = pickTopHost(bucket)
  }

  watch(elRef, sync, { immediate: true, flush: 'post' })
  onBeforeUnmount(() => sync(null))
}
