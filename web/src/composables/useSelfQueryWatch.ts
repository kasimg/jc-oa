// KeepAlive 失活页仍会收到 route.query 变化: 调用时固化目标路由名，
// 回调首行判 route.name === routeName，不匹配直接跳过，防跨页串扰。
import { watch } from 'vue'
import type { WatchCallback } from 'vue'
import { useRoute } from 'vue-router'

export function useSelfQueryWatch<T>(
  routeName: string,
  source: () => T,
  callback: WatchCallback<T, T>,
): void {
  const route = useRoute()
  watch(source, (value, oldValue, onCleanup) => {
    if (route.name !== routeName) return
    callback(value, oldValue, onCleanup)
  })
}
