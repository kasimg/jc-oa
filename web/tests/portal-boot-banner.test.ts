// 门户换水失败显式化挂载钉 (L24): 5 处 ensure 调用点 (行文 4 页 + PortalLayout 壳) 各挂对应域的
// DataLoadBanner —— 真轨 boot 失败不再吞错回落种子后, 失败必须显式说出来; 这几条扫源文件钉住
// 「挂载存在 + tag 与该页消费的域对应 + 同页同域不重复」, 防回归删条/漏挂。
// 组件行为 (无错不渲染/有错渲染/点重试回调) 已在 tests/render.test.ts 钉; 守卫空态
// (档案缺失中性放行) 已在 tests/portal-shell.test.ts 钉, 此处不重复。
// 另钉 PortalLayout 挂 ToastHost (AP1): 门户 toast() 的唯一渲染出口, 摘掉它全部气泡哑火
// (抽屉校验「联系人/收款账户」段错误只走 toast 一条路, 在门户零反馈)。
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const read = (p: string): string => readFileSync(fileURLToPath(new URL(p, import.meta.url)), 'utf8')

const LAYOUT = '../portal/src/PortalLayout.vue'
const HOME = '../portal/src/views/home/index.vue'
const PROJECTS = '../portal/src/views/projects/index.vue'
const DETAIL = '../portal/src/views/projects/detail.vue'
const SETTLE = '../portal/src/views/settle/index.vue'

/** 一处挂载 = 组件引用 + 指定 tag 的 banner 恰出现 n 次 (retry 绑定同域 ensure 由 tag 唯一性连带) */
function countTag(src: string, tag: string): number {
  return src.split(`tag="${tag}"`).length - 1
}

describe('L24 门户换水失败警示条挂载 (5 处调用点)', () => {
  it('PortalLayout 壳挂 suppliers 域 (受限/待完善横幅的载体 —— 换水失败时 sup=null 两横幅静默消失, 此条补空档)', () => {
    const src = read(LAYOUT)
    expect(src).toContain("import DataLoadBanner from '@/components/DataLoadBanner.vue'")
    expect(countTag(src, 'suppliers')).toBe(1)
    expect(src).toContain('retry="() => void ensureSuppliersBoot()"')
  })

  it('首页挂 projects + settles 两条 (suppliers 在壳上不重复)', () => {
    const src = read(HOME)
    expect(countTag(src, 'projects')).toBe(1)
    expect(countTag(src, 'settles')).toBe(1)
    expect(countTag(src, 'suppliers')).toBe(0)
  })

  it('我的项目列表挂 projects', () => {
    const src = read(PROJECTS)
    expect(countTag(src, 'projects')).toBe(1)
    expect(countTag(src, 'settles')).toBe(0)
  })

  it('项目详情挂 projects, 且在「没找到」空态之前 (失败不能被空态卡吞成查无此项目假象)', () => {
    const src = read(DETAIL)
    expect(countTag(src, 'projects')).toBe(1)
    const bannerAt = src.indexOf('<DataLoadBanner')
    // 空态卡锚用副文案 (主标题字样在本测试外的模板注释里也出现, indexOf 会被注释抢先命中)
    const emptyAt = src.indexOf('它可能已经结束')
    expect(bannerAt).toBeGreaterThan(-1)
    expect(emptyAt).toBeGreaterThan(-1)
    expect(bannerAt).toBeLessThan(emptyAt)
  })

  it('结算与对账挂 settles', () => {
    const src = read(SETTLE)
    expect(countTag(src, 'settles')).toBe(1)
    expect(countTag(src, 'projects')).toBe(0)
  })
})

describe('门户壳挂 ToastHost (AP1)', () => {
  it('PortalLayout import 并挂载全局气泡宿主 (主站 MainLayout 同款, fixed 定位不占布局)', () => {
    const src = read(LAYOUT)
    expect(src).toContain("import ToastHost from '@/components/ToastHost.vue'")
    expect(src).toContain('<ToastHost />')
  })
})
