// 角色权限配置 + 菜单变更记录保真单测 (F122, diff-R16 §8 · SRC PermTree.vue:52-64 / SysAdmin.vue:366,871,875-877,888-899,907,561-575)
// 覆盖: permIndex 祖先/后代索引真实语义 (勾子回填祖先 + grp 不进祖先链) / drawer+页签两份扫描钉
//       (计数拆分、继承 alert、超管警示与锁定、关闭钮、保存回执文案逐字) / 变更记录搜索
import { describe, expect, it, vi } from 'vitest'

// 视图源码扫描要读文件: stub 'mock' 关掉 data/sysadmin 自挂的 bootstrap 预取 (同 sysadmin.test.ts 惯例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import { PERM_TREE, permIndex } from '@/data/perm-tree'
import { injectSystemBaseline } from './fixtures/system-baseline'

// 权限树出厂恒空 (2026-10-21 演示行清出 src): permIndex() 在下方 describe 采集期就要有内容,
// 所以基线在模块顶层注入一次 (本文件只读树、不 mutate 行, 无用例间泄漏风险)
injectSystemBaseline()

const PANEL = readFileSync('src/components/SysPermPanel.vue', 'utf8')
const MENU = readFileSync('src/components/SysMenuTab.vue', 'utf8')

describe('permIndex · 祖先回填索引照 SRC PermTree.vue:52-64 (F122 的根因)', () => {
  const { rows, desc, anc } = permIndex()
  it('rows 拍平含 4 级全部节点, depth 随层级递增', () => {
    expect(rows.length).toBe(224) // KB2: +公司资料 4 节点 (M2 退役 4 行后 220 → 224); V292 退役 act:att.archive → 223; V323 +2 → 225; ticket 06 退役 act:settle.permit → 224
    const d = (k: string): number | undefined => rows.find((r) => r.node.k === k)?.depth
    expect(d('grp:G1')).toBe(0)
    expect(d('menu:sysadmin')).toBe(1)
    expect(d('page:sysadmin')).toBe(2)
    expect(d('act:role')).toBe(3)
  })
  it('勾 act 回填整条祖先链 (菜单没勾时其下勾选不生效)', () => {
    expect(anc.get('act:user.manage')).toEqual(['menu:sysadmin', 'page:sysadmin'])
    expect(anc.get('page:sysadmin')).toEqual(['menu:sysadmin'])
    expect(anc.get('menu:sysadmin')).toEqual([])
  })
  it('分组节点不是权限点: 渲染进 rows, 但一律不进祖先链 → 保存的 points 不会混入 grp:', () => {
    expect(rows.some((r) => r.node.group)).toBe(true)
    for (const chain of anc.values()) expect(chain.some((k) => k.startsWith('grp:'))).toBe(false)
  })
  it('desc = 全部后代不含自身 (自身由 toggle 显式 add)', () => {
    const d = desc.get('menu:sysadmin') ?? []
    expect(d).toContain('page:sysadmin')
    expect(d).toContain('act:role')
    expect(d).not.toContain('menu:sysadmin')
  })
  it('索引与 PERM_TREE 同源 (API 轨 hydrate 后须重算, 故组件里是 computed)', () => {
    expect(PERM_TREE.length).toBeGreaterThan(0)
    expect(permIndex().rows.length).toBe(rows.length)
  })
})

describe('drawer (SysPermPanel) · 联动/计数/继承/超管锁定 (SRC SysAdmin.vue:875-899,907 扫描钉)', () => {
  it('勾选联动: 向下 + 回填祖先, 继承点跳过', () => {
    expect(PANEL).toContain('for (const d of FLAT.value.desc.get(k) ?? []) if (!inherited.value.has(d)) next.add(d)')
    expect(PANEL).toContain('for (const a of FLAT.value.anc.get(k) ?? []) if (!inherited.value.has(a)) next.add(a)')
    expect(PANEL).toContain('if (locked.value || isInherited(k)) return')
    expect(PANEL).toContain('const FLAT = computed(() => permIndex())')
  })
  it('取消只删后代, 不反删祖先 (祖先可能因别的子点被勾而保留)', () => {
    expect(PANEL).toMatch(/next\.delete\(k\)[\s\S]{0,80}for \(const d of FLAT\.value\.desc\.get\(k\) \?\? \[\]\) next\.delete\(d\)/)
    expect(PANEL).not.toMatch(/next\.delete\(k\)[\s\S]{0,200}FLAT\.value\.anc/)
  })
  it('「已勾选 N 个」取自选数, 继承另列一段 (SRC :875-877 两支不混计; 计数行「置灰不可取消」尾注 2026-11-02 提示文案精简退役)', () => {
    expect(PANEL).toContain('const ownCount = computed(() => own.value.size)')
    expect(PANEL).toContain('const inhCount = computed(() => inherited.value.size)')
    expect(PANEL).toContain('已勾选 <span class="num font-bold text-ink">{{ ownCount }}</span> 个')
    expect(PANEL).toContain('，另继承 <span class="num font-bold text-ink">{{ inhCount }}</span> 个')
    // 「，另继承」必须紧贴开标签, 否则 Vue 把换行缩进折成一个空格 → 渲染成「个 ，另继承」(SRC :875 同款排版)
    expect(PANEL).toContain('v-if="inhCount">，另继承')
    expect(PANEL).not.toContain('checkedCount')
  })
  it('drawer 副题两支逐字 (有父 → 继承自「父名」· 勾选功能点，保存即生效)', () => {
    expect(PANEL).toContain('`继承自「${parentName.value}」· 勾选功能点，保存即生效`')
    expect(PANEL).toContain("'勾选功能点，保存即生效'")
  })
  it('继承说明 alert 缩为一句 (drawer 版, 无「并集去重」; 2026-11-02 提示文案精简)', () => {
    expect(PANEL).toContain('该角色继承自「<b>{{ parentName }}</b>」。<b>继承来的 {{ inhCount }} 个功能点已置灰</b>。')
    expect(PANEL).not.toContain('并集去重')
  })
  it('管理员超管警示一句 + 批量钮/复选框/保存全锁 (警示解释分句 2026-11-02 提示文案精简退役)', () => {
    expect(PANEL).toContain('<b>管理员是超级用户</b>：菜单恒为全部、权限恒为全集，功能点勾选对它不生效。')
    expect(PANEL).toContain('const locked = computed(() => props.role?.base === \'admin\')')
    expect(PANEL).toContain(':disabled="locked || isInherited(row.node.k)"')
    expect(PANEL).toContain(':disabled="saving || locked"')
    expect((PANEL.match(/:disabled="locked"/g) ?? []).length).toBe(3) // 全选/反选/清空
  })
  it('drawer 底部「关闭」钮 (尾 hint 句 2026-11-02 提示文案精简退役)', () => {
    expect(PANEL).toContain('@click="emit(\'close\')"')
    expect(PANEL.match(/关闭/g)!.length).toBeGreaterThan(0)
  })
  it('保存回执逐字照 SRC :366 (不再用「X 权限已保存并生效」)', () => {
    expect(PANEL).toContain("toast('权限已保存 —— 你自己立即生效，其他已登录的人刷新页面后生效')")
    expect(PANEL).not.toContain('权限已保存并生效')
  })
})

// SysPermTab 独立页签 2026-11-04 裁撤 (页内页签形态收进 SysPermPanel), TAB 侧扫描钉随之退役;
// drawer 侧 (PANEL) 语义钉全量保留 —— 唯一入口后即「一套语义」本尊。

describe('菜单管理页签只读化 (L01, 2026-10-02 —— 原「变更记录搜索」扫描钉随变更记录区整体退役)', () => {
  it('侧边栏由代码固定: 不再有启停/编辑/变更记录那套假逻辑 (页头说明句 2026-11-02 提示文案精简退役)', () => {
    expect(MENU).not.toContain('侧边栏已生效')
    expect(MENU).not.toContain('变更记录')
    expect(MENU).not.toContain('SysMenuModal')
  })
})
