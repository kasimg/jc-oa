# 嘉创 OA · uniCloud 支付宝云

此目录是 `app/`（经典 uni-app 工程）的 uniCloud 支付宝云开发根目录。它只承载 UniPush 中继，
不承载 OA 的客户、项目、收入、审批、消息、会话或权限数据；这些仍由 `server/`
的 `/api/*` 提供。

## 在 HBuilderX 关联服务空间

1. 项目导入与真机链走 `bash app/tools/uniapp-test.sh`（脚本 `common_ready` 幂等导入，
   重跑安全，不用在 GUI 里手工导入工程；skill `uniapp-test` 有铁律与实测坑）。
2. 右键 `uniCloud-alipay`，选择“关联云服务空间或项目”。
3. 选择已创建的支付宝云服务空间；关联信息由 HBuilderX 本地维护，不提交到 Git。
4. 打开 `cloudfunctions/unipush-relay` 的云函数详情，在环境变量中配置
   `UNIPUSH_APP_ID` 与 `PUSH_RELAY_SECRET`。密钥不写入源码、提交记录或客户端。
5. 上传部署 `unipush-relay`，再为它配置云函数 URL 化入口。

将 URL 化地址和同一份中继密钥配置到 OA 后端后，推送验证走
`bash app/tools/uniapp-test.sh push-test`（skill `uniapp-test`「推送测试 SOP」；
server 侧无 `/api/push/test` 端点，只有 bind/unbind/status 三条设备登记端点）。
正式版 UniPush 所需平台表与厂商通道配置按 DCloud 控制台提示完成。
