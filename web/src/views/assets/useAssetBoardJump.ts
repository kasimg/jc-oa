// 看板卡跳转落地 (批次8 AB7) — /assets 台账页签挂 AssetBoardPanel 用: 就地换页签 + 挂与卡片
// 计数同支的筛选 (assetboard.boardFilterMatch, 「卡片 N 件跳过去 M 条」从根上杜绝) + 低库存开
// 预警配置弹窗 (asset.edit 闸后, 无权限落台账页签) + ?jump= 跨页落地即 replace 抹参。
// 收进 composable 是给 A6 让行: assets/index.vue 已贴着巨页红线, 落地行为整体搬出视图。
// 住本页目录不住 src/composables/ (域边界从严刀 2026-11-07 迁回): 只服务 /assets 一页、吃资产看板域
// data/assetboard —— 公共层 composables 零域知识 (arch-guard 域边界钉)。
import { onActivated, onMounted, shallowRef, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BOARD_JUMP, type BoardCardKey } from '@/data/assetboard'

/** 台账页签 key (与 assets/index.vue TABS 同序; BOARD_JUMP.tab 仍是数据层下标口径, 落地在此折转) */
export type AssetTabKey = 'ledger' | 'flow' | 'repair' | 'board'
const TAB_KEYS: readonly AssetTabKey[] = ['ledger', 'flow', 'repair', 'board']

export function useAssetBoardJump(
  tab: Ref<AssetTabKey>, warnOpen: Ref<boolean>, canEdit: Ref<boolean>, page: Ref<number>,
): { jumpKey: Ref<BoardCardKey | null>; applyJump: (k: BoardCardKey) => void } {
  const route = useRoute()
  const router = useRouter()
  const jumpKey = shallowRef<BoardCardKey | null>(null)

  function applyJump(k: BoardCardKey): void {
    const j = BOARD_JUMP[k]
    if (j.path) { void router.push(j.path); return }
    if (j.warn) { if (canEdit.value) warnOpen.value = true; else tab.value = 'ledger'; return }
    tab.value = TAB_KEYS[j.tab ?? 0] ?? 'ledger'
    jumpKey.value = j.f ? k : null
    page.value = 1
  }

  /** ?jump= 落地即换页签, 然后只抹 jump 键 (别的 query 参数不是这里的事, 不整包抹) */
  function applyFromQuery(): void {
    const k = String(route.query.jump ?? '')
    if (!(k in BOARD_JUMP)) return
    applyJump(k as BoardCardKey)
    const q = { ...route.query }
    delete q.jump
    void router.replace({ query: q })
  }

  // KeepAlive 复用语义: /assets 在 MainLayout 按 routeTabKey 缓存, 签已开时再次 push 带
  // ?jump= 只触发 onActivated (onMounted 不重跑), 落地筛选必须两钩子都接 —— onMounted 是
  // 非 KeepAlive 场景的兜底; mounted 标志防 KeepAlive 下首启 mounted→activated 连发双跑。
  let mounted = false
  onMounted(() => {
    mounted = true
    applyFromQuery()
  })
  onActivated(() => {
    if (mounted) { mounted = false; return } // 首启连发: mounted 刚跑过, 跳过
    applyFromQuery()
  })

  return { jumpKey, applyJump }
}
