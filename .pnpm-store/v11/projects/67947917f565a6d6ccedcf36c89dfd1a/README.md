# AI 报备管理前端

基于 Vue 3、TypeScript、Vite 和 Element Plus 的报备管理页面。

## 本地运行

后端默认运行在 `http://localhost:8080`，前端开发服务器默认运行在 `http://localhost:5173`。

```powershell
pnpm install
pnpm dev
```

生产构建：

```powershell
pnpm build
```

## 接口配置

页面左下角的“连接设置”支持修改：

- 后端接口地址
- `X-Admin-Key` 管理密钥

这些配置只保存在浏览器当前会话中，不会写入源码或持久化到磁盘。

后端需要允许前端来源访问。当前后端默认允许 `http://localhost:5173`。
