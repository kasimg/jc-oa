// 行钮图标集 (列表优化刀 2026-11-12): OaTable 行级操作钮 = 纯图标方钮 —— 等宽天然成立,
// 全称文案保留在悬浮 title/aria 与「更多」菜单 (零语义损失)。独立模块: OaTable 的非 setup
// script 块放不住运行时值 (编译器只保类型), 值与类型在此单源, 新动作先在此加键再配 icon。
// namespace 导入 (非逐个具名): 30 个具名一起 import 会踩 vite-node ssr 转换缺陷
// (vitest 下 ReferenceError, 少量则无事; dev/build 的 esbuild 路径无此问题)
import * as Lucide from 'lucide-vue-next'
import type { FunctionalComponent } from 'vue'

export const ACT_ICONS = {
  check: Lucide.Check,
  x: Lucide.X,
  pencil: Lucide.Pencil,
  trash: Lucide.Trash2,
  eye: Lucide.Eye,
  send: Lucide.Send,
  undo: Lucide.Undo2,
  bell: Lucide.BellRing,
  merge: Lucide.GitMerge,
  calendar: Lucide.CalendarClock,
  users: Lucide.Users,
  userPlus: Lucide.UserPlus,
  userMinus: Lucide.UserMinus,
  key: Lucide.KeyRound,
  banknote: Lucide.Banknote,
  wrench: Lucide.Wrench,
  file: Lucide.FileText,
  link: Lucide.Link2,
  copy: Lucide.Copy,
  lock: Lucide.Lock,
  unlock: Lucide.LockOpen,
  play: Lucide.Play,
  hand: Lucide.Hand,
  branch: Lucide.GitBranch,
  printer: Lucide.Printer,
  refresh: Lucide.RefreshCw,
  list: Lucide.List,
  plus: Lucide.Plus,
  scale: Lucide.Scale,
  flag: Lucide.Flag,
  clipboardCheck: Lucide.ClipboardCheck,
  download: Lucide.Download,
  upload: Lucide.Upload,
  chev: Lucide.ChevronsUpDown,
} as const satisfies Record<string, FunctionalComponent>

export type OaActIcon = keyof typeof ACT_ICONS
