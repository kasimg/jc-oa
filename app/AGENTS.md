# app/AGENTS.md — 嘉创 OA 移动端

> 经典 uni-app（Vue3 + TS + Vite CLI 工程），HBuilderX 真机链。跨子树约定回 `../AGENTS.md`；机器规则真值 `../harness/rules/app.json`。

## 布局与分层

- `src/pages`/`src/components`（视图）→ `src/data`（pinia 状态 + IO，唯一接口调用方）→ `src/biz`（纯规则，vitest 主战场）；`src/api` 仅被 data 引用。
- UI 组件 wot-design-uni（easycom 按需引入），样式引擎 UnoCSS；设计令牌单源 `src/styles/tokens.css`。
- 红线总纲 `app/.agents/rules/红线总纲.md`——每条标「谁拦它」，跨端纪律 link 节在文首。

## 命令

```
pnpm dev:app / build:app        # App 端编译（产物 dist/；云打包走 uniapp-test.sh pack）
pnpm lint / type-check / test   # 门禁三板斧（harness app 作用域，pre-commit 自动分流）
bash app/tools/uniapp-test.sh   # 真机链唯一入口（skill uniapp-test：铁律与实测坑见彼，此处不抄）
```

- 联调 api/web 起停走仓根 `scripts/dev.sh`（槽位制）；app 编译/真机/打包走 uniapp-test.sh。
- 真机联调地址：`.env.development.local` 覆盖 `VITE_API_BASE`（`*.local` 已 gitignore，不入仓）。
- 收口必跑 `node harness/verify.mjs fast`（lint/typecheck/vitest 三条）；验收 = fast 全绿 + full 的 App 端编译绿 + 真机链自测。

## 身份与分发（阶段制）

- manifest 中 `appid`（占位 `__UNI__REPLACE_ME`）与高德 `appkey_android` 打包前按自有 DCloud/高德账号配置；包名 `com.gatrondata.oa` 可按需替换。
- 阶段 0 = 真机调试：常规走标准基座（`run`）；**测推送必须自制自定义调试基座**（manifest 已勾 Push，标准基座 cid 属 DCloud 测试应用收不到），制作走 `bash app/tools/uniapp-test.sh base build --yes-i-know-cost`（钦定包名+DCloud 云端证书，`run --custom`），全套真机/打包链已 CLI 化、GUI 零手点（见 skill `uniapp-test` 铁律 6）。阶段 1 = 云打包前生成新 Android keystore（务必备份）。
- 推送中继 `uniCloud-alipay/cloudfunctions/unipush-relay`（沿用旧部署，凭证不入仓）；manifest 已启用 Push（uniPush 2.0+离线推送），server 侧凭据 `PUSH_RELAY_URL/SECRET` 走 Linux 机 `server/dev-env.local`，两处齐了渠道才激活。自制基座与 uniPush 配置页同源：云端证书（同账号同包名）即外包实测时登记的 SHA1，DCloud 侧零改动。
