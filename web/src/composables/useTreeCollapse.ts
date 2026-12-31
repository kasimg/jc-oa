import { reactive } from 'vue'

/**
 * 树形/画布/扁平折叠表共用的节点折叠态登记。
 * 键存在表示收起，默认全展开。
 */
export function useTreeCollapse() {
  const collapsed = reactive<Record<string, true>>({})

  function isCollapsed(id: string): boolean {
    return Boolean(collapsed[id])
  }

  function toggle(id: string): void {
    if (collapsed[id]) delete collapsed[id]
    else collapsed[id] = true
  }

  function expand(id: string): void {
    if (collapsed[id]) delete collapsed[id]
  }

  return {
    collapsed,
    isCollapsed,
    toggle,
    expand,
  }
}
