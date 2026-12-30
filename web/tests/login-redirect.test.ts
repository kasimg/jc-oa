// @vitest-environment jsdom
// 登录回跳 (2026-11-07 待拍板清账 B6b, 总板 283「只认站内地址」): 钉三件事 ——
// ① 校验单源 utils/redirect.safeRedirect 只放站内地址, 开放跳转的常见绕法逐条拒 (协议头 / 协议相对 //、/\ /
//    浏览器会剔掉的 tab·换行 / 回登录页自身 / 非字符串), loginHref 拼 401 出口地址可逆;
// ② 路由守卫未登录拦去 /login 时带 ?redirect=<原地址>, 首页 / 不带 (复制资料链接 → 同事登录后直达);
// ③ 登录页源钉: 回跳目标在 setup 读一次地址栏 (强制改密卡不换页, 改密重登后同一出口回跳), 整页重载出口不变。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { beforeAll, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp } from 'vue'

// 守卫腿只验前端本地判定, 固定 mock 轨免得挂载时真打接口 (menu-permission-filter 同款)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import App from '@/App.vue'
import { router } from '@/router'
import { REDIRECT_KEY, loginHref, loginRoute, safeRedirect } from '@/utils/redirect'

// jsdom 环境的全局 URL 是 jsdom 实现, fileURLToPath 不认 —— 按 vitest 工作目录 (web/) 取源 (supplier-draft-c4 同款)
const read = (p: string): string => readFileSync(join(process.cwd(), p), 'utf8')

describe('safeRedirect: 只认站内地址', () => {
  it('站内路径原样放行 (查询 / 锚点保留, 点段按 URL 规范化)', () => {
    expect(safeRedirect('/kbfiles?focus=K-12')).toBe('/kbfiles?focus=K-12')
    expect(safeRedirect('/project/PRJ-D101#settle')).toBe('/project/PRJ-D101#settle')
    expect(safeRedirect('/personnel/detail/12?tab=career&x=1')).toBe('/personnel/detail/12?tab=career&x=1')
    expect(safeRedirect('/a/../kbfiles')).toBe('/kbfiles')
    expect(safeRedirect('/')).toBe('/')
  })

  it('协议头: 绝对地址 / 伪协议一律拒', () => {
    for (const bad of ['https://evil.example', 'http://evil.example/kbfiles', 'HTTPS://evil.example',
      'javascript:alert(1)', 'data:text/html,<b>x</b>', 'mailto:a@b.c', 'ftp://evil.example']) {
      expect(safeRedirect(bad), bad).toBe('')
    }
  })

  it('协议相对: // 与 /\\ 开头拒 (浏览器把反斜杠当斜杠, 都会跳外站)', () => {
    for (const bad of ['//evil.example', '//evil.example/kbfiles?focus=1', '///evil.example',
      '/\\evil.example', '/\\/evil.example', '\\\\evil.example', '\\/evil.example']) {
      expect(safeRedirect(bad), bad).toBe('')
    }
  })

  it('控制字符: 浏览器解析前剔掉 tab/换行, /<tab>/evil 剔完就是 //evil —— 一律拒', () => {
    for (const bad of ['/\t/evil.example', '/\n/evil.example', '/\r\n/evil.example', '/\\\t/evil.example',
      '/kbfiles\u0000', '/\u007f/evil.example']) {
      expect(safeRedirect(bad), JSON.stringify(bad)).toBe('')
    }
  })

  it('非 / 开头 (相对地址 / 编码过的斜杠 / 前导空格) 与非字符串拒', () => {
    for (const bad of ['evil.example', 'kbfiles', '%2F%2Fevil.example', ' /kbfiles', '', '.', '?x=1', '#a']) {
      expect(safeRedirect(bad), bad).toBe('')
    }
    for (const bad of [null, undefined, 42, ['/kbfiles'], { path: '/kbfiles' }]) {
      expect(safeRedirect(bad)).toBe('')
    }
  })

  it('回登录页自身拒 (大小写 / 尾斜杠 / %编码 / 点段 / 带参 —— vue-router 都会匹配到登录页)', () => {
    for (const bad of ['/login', '/login?redirect=/kbfiles', '/LOGIN', '/login/', '/%6Cogin', '/./login', '/kbfiles/../login#x']) {
      expect(safeRedirect(bad), bad).toBe('')
    }
    // 门户站内路径同样放行 (门户与主站共用本单源, 登录页同为 /login)
    expect(safeRedirect('/portal/settle')).toBe('/portal/settle')
  })
})

describe('loginHref / loginRoute: 401 出口与守卫的回跳目标', () => {
  it('站内地址编码进 ?redirect=, 登录页按 URLSearchParams 读回再校验 = 原地址 (可逆)', () => {
    const href = loginHref('/kbfiles?focus=K-12&x=a b')
    expect(href.startsWith(`/login?${REDIRECT_KEY}=`)).toBe(true)
    const back = new URLSearchParams(href.slice(href.indexOf('?'))).get(REDIRECT_KEY)
    expect(safeRedirect(back)).toBe(safeRedirect('/kbfiles?focus=K-12&x=a b'))
    expect(loginRoute('/kbfiles?focus=K-12')).toEqual({ name: 'login', query: { [REDIRECT_KEY]: '/kbfiles?focus=K-12' } })
  })

  it('首页 / 、不合格地址、登录页自身 → 裸 /login (首页即默认落点, 不带)', () => {
    for (const cur of ['/', '//evil.example', 'https://evil.example', '/login?redirect=/x']) {
      expect(loginHref(cur), cur).toBe('/login')
      expect(loginRoute(cur), cur).toEqual({ name: 'login' })
    }
  })
})

describe('路由守卫: 未登录拦去登录页带 redirect', () => {
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  // 首次导航懒加载登录页落定再开跑 (menu-permission-filter 同款竞态注释)
  beforeAll(async () => {
    await router.isReady()
  })

  it('复制资料链接场景: /kbfiles?focus=<id> → /login?redirect=/kbfiles?focus=<id>', async () => {
    localStorage.removeItem('oa-copy.session')
    await router.push('/kbfiles?focus=K-12')
    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query[REDIRECT_KEY]).toBe('/kbfiles?focus=K-12')
    // 登录页拿到的就是可直接整页跳的站内地址
    expect(safeRedirect(router.currentRoute.value.query[REDIRECT_KEY])).toBe('/kbfiles?focus=K-12')
  })

  it('详情深链同理; 首页 / 不带 redirect', async () => {
    localStorage.removeItem('oa-copy.session')
    await router.push('/project/PRJ-D101')
    expect(router.currentRoute.value.query[REDIRECT_KEY]).toBe('/project/PRJ-D101')
    await router.push('/')
    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query[REDIRECT_KEY]).toBeUndefined()
  })
})

describe('登录页与 401 出口接线 (源钉)', () => {
  const login = read('src/views/login/index.vue')
  const main = read('src/main.ts')

  it('登录页: setup 读一次地址栏 redirect 走校验单源; 有目标先整页回跳, 否则落员工中心', () => {
    expect(login).toContain('const backTo = safeRedirect(new URLSearchParams(window.location.search).get(REDIRECT_KEY))')
    expect(login).toContain('window.location.href = backTo')
    expect(login.indexOf('window.location.href = backTo')).toBeLessThan(login.indexOf("window.location.href = '/mine'"))
  })

  it('强制改密分支同一出口: 改密重登成功后走 enterHome (redirect 留在地址栏, 一路带到最终落地)', () => {
    const pwd = login.slice(login.indexOf('async function submitPassword'))
    expect(pwd).toContain('enterHome()')
  })

  it('401 出口: 带上当前站内地址整页回登录页, 已在登录页不跳 (防重入死循环)', () => {
    expect(main).toContain("if (pathname !== '/login') window.location.href = loginHref(`${pathname}${search}${hash}`)")
  })

  it('入职登记匿名页 (/entry/:token) 定向豁免: 401 不跳登录, 启动不预取 /me 与业务参数', () => {
    expect(router.resolve('/entry/tok-1').name).toBe('entry-form')
    expect(main).toContain("const isEntryFormPage = (): boolean => router.resolve(window.location.pathname).name === 'entry-form'")
    const handlerAt = main.indexOf('setUnauthorizedHandler(() => {')
    const handlerEnd = main.indexOf('\n})', handlerAt)
    expect(handlerAt).toBeGreaterThan(-1)
    expect(main.slice(handlerAt, handlerEnd)).toContain('if (isEntryFormPage()) return')
    expect(main).toMatch(/if \(isEntryFormPage\(\)\) \{[\s\S]*?mountApp\(\)[\s\S]*?\} else \{[\s\S]*?syncAppParams\(\)/)
  })
})
