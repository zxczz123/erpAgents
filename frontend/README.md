# erpAgents 前端

本目录是 [erpAgents](https://github.com/zxczz123/erpAgents) 的 Web 管理界面，基于 Next.js 16、React 19 和 Tailwind CSS 4。

## 本地开发

```bash
npm install
npm run dev
```

浏览器打开 [http://localhost:3000](http://localhost:3000)。后端服务和认证配置请按根目录 README 的启动说明准备。

## 常用命令

```bash
npm run dev       # 启动开发服务器
npm run build     # 生产构建
npm run start     # 启动生产构建
npm run lint      # 类型检查 + ESLint
```

页面入口在 `src/app/page.tsx`，主要界面组件在 `src/components/` 下。
