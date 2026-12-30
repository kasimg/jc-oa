// 项目详情 9 个栏目的第二竖栏定义（短名称 ≤ 4 字，悬停 title 展示全称及计数）。
import {
  Building2,
  CalendarDays,
  History,
  LayoutDashboard,
  ListChecks,
  Receipt,
  Tag,
  Users,
  Wallet,
} from 'lucide-vue-next'
import type { RailSubTab } from '@/layouts/railLayout'

export type ProjectDetailTabKey =
  | 'overview'
  | 'daily'
  | 'pricing'
  | 'parties'
  | 'basetasks'
  | 'baseInternalSettle'
  | 'settle'
  | 'members'
  | 'logs'

export function buildProjectDetailSubTabs(dailyDays: number, settleCount: number): RailSubTab[] {
  return [
    { name: 'overview', title: '概览', shortLabel: '概览', icon: LayoutDashboard },
    {
      name: 'daily',
      title: dailyDays ? `日报 · ${dailyDays} 天` : '日报',
      shortLabel: '日报',
      icon: CalendarDays,
    },
    { name: 'pricing', title: '计价配置', shortLabel: '计价', icon: Tag },
    { name: 'parties', title: '供应商与量', shortLabel: '供应', icon: Building2 },
    { name: 'basetasks', title: '基地任务', shortLabel: '基地', icon: ListChecks },
    { name: 'baseInternalSettle', title: '基地内部结算', shortLabel: '内结', icon: Wallet },
    {
      name: 'settle',
      title: settleCount ? `结算申请 · ${settleCount}` : '结算申请',
      shortLabel: '结算',
      icon: Receipt,
    },
    { name: 'members', title: '项目成员', shortLabel: '成员', icon: Users },
    { name: 'logs', title: '变更留痕', shortLabel: '留痕', icon: History },
  ]
}
