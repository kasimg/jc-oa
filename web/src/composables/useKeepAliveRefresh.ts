// KeepAlive 页统一口(多标签刀1,设计 §2.2/§3.2-2):
// ① 每次露面(含首次挂载 —— KeepAlive 下 onMounted/onActivated 双触发,数据拉取统一只走
//    onActivated,首启不双请求)静默重拉;② 滚动位置随签存/恢复 —— KeepAlive 缓存组件不缓存
//    window 滚动,不还原会带着上一签的滚动位置歪进新页。
// 数据新鲜度口径:reload = ensure(幂等单飞).then(拷贝 reactive 表) —— 本仓数据单源是模块级
// 表,写动作直改表,切回拷贝即见最新;跨端漂移由 F5 整页重载兜底。
// 只给「页内 reload 型」页面接;reactive 表直驱页(computed 直接吃表)数据自动新鲜,不接。
import { onActivated, onDeactivated } from 'vue'
import { useRoute } from 'vue-router'
import { routeTabKey } from '@/utils/route-key'

const SCROLL_POS = new Map<string, number>()

/** key 在 setup 时固化:KeepAlive 实例与签一一对应(列表页=name,详情页=fullPath),
 *  不能在 deactivated 里现取 route —— 那时 currentRoute 已经是新页,会记错格子 */
export function useKeepAliveRefresh(reload: () => void): void {
  const key = routeTabKey(useRoute())
  onDeactivated(() => {
    SCROLL_POS.set(key, window.scrollY)
  })
  onActivated(() => {
    reload()
    // 取出即清: 恢复滚动后这个键的用途已完成 (下一次离开 deactivated 会重新记),
    // 不清则 Map 随签开合只增不清
    const pos = SCROLL_POS.get(key)
    window.scrollTo({ top: pos ?? 0 })
    if (pos !== undefined) SCROLL_POS.delete(key)
  })
}
