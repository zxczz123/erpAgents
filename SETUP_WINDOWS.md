# Windows 本机环境配置说明（无 Docker）

本文件记录在 **Windows 10 (19045) / AMD64** 上把本项目在本机跑起来时实际做了哪些配置、如何启停、验证结果和已知限制。

> 仓库自带的 `docker compose up` 方案需要 Docker Desktop 和 WSL2；本机两者都没有安装，因此采用「原生 Windows 进程」方案：本地 MongoDB + 本地 MySQL + 本地 Spring Boot ERP + 本地 Python 服务 + 本地 Next.js。
> 新增的只有 `.env`（被 git 忽略）、`erp-server/`（Spring Boot + MySQL）、`scripts/*_local.ps1`、两个验证脚本，以及前端 `dev:webpack` npm 脚本。

## 1. 已安装/配置的组件

| 组件 | 版本 | 位置 / 说明 |
|---|---|---|
| Python | 3.12.13 | `uv` 安装的独立 CPython，虚拟环境在 `ERP-AGENT-open-source\.venv` |
| 后端依赖 | `requirements.lock` 全量锁定版本 | 用 `uv pip` 安装到 `.venv`，含 `pip` |
| Node.js / npm | v24.22.0 / 11.19.1 | 前端依赖已用 `npm ci` 安装 |
| MongoDB | 7.0.19（Windows x86_64 免安装版） | `C:\mongodb\bin\mongod.exe`，数据 `C:\mongodb\data`，日志 `C:\mongodb\log\mongod.log` |
| MySQL | 8.0.45（Windows 服务 `MySQL80`） | `127.0.0.1:3306`，`root` / `123123`，库 `motoparts_erp` |
| ERP | Spring Boot 3.5（Java 21，`erp-server/`） | 供应商、零件、库存、订单都持久化到 MySQL；首次启动自动建表并写入演示数据 |
| 沙箱 | `SANDBOX_BACKEND=state` | 无 Docker，代码执行不落到宿主机，也没有容器隔离 |

安装依赖时使用了本机已有代理 `http://127.0.0.1:7897`（GitHub / PyPI / npm），仅安装阶段需要；服务运行不依赖代理。

## 2. 端口与进程

| 服务 | 地址 | 启动命令 |
|---|---|---|
| 前端（Next.js） | http://localhost:3000 | `node frontend/node_modules/next/dist/bin/next dev --webpack` |
| 后端（FastAPI） | http://localhost:8000 | `.venv\Scripts\python -m src.api_view.web_main` |
| MCP（FastMCP SSE） | http://localhost:9000 | `.venv\Scripts\python -m src.mcp_server.server_main` |
| ERP（Spring Boot） | http://localhost:8081 | `java -jar erp-server\target\erp-server.jar` |
| MySQL | 127.0.0.1:3306 | Windows 服务 `MySQL80`（`Start-Service MySQL80`） |
| MongoDB | mongodb://127.0.0.1:27017 | `C:\mongodb\bin\mongod.exe --dbpath C:\mongodb\data ...` |

## 3. `.env` 配置

已从 `.env.example` 生成 `ERP-AGENT-open-source\.env`（`.gitignore` 已忽略，不会提交）。关键项：

```dotenv
DEEPSEEK_API_KEY=<本机已有的 DeepSeek Key>
LLM_MODEL=deepseek-flash
LLM_BASE_URL=https://api.deepseek.com
MONGODB_URI=mongodb://127.0.0.1:27017
ERP_BASE_URL=http://127.0.0.1:8081
MCP_SERVER_URL=http://127.0.0.1:9000
SANDBOX_BACKEND=state
SANDBOX_ALLOW_LOCAL_FALLBACK=false
REVIEW_ROUTER_PROVIDER=deepseek
```

- Key 取自本机 `D:\code\workspace_pycharm_llm\PythonProject3\.env` 中已有的 `DEEPSEEK_API_KEY`，已用 `deepseek-flash` 实测可用。需要换成自己的 Key 时，只改这一行并重启后端即可。
- `MONGODB_URI` 必须显式填写；`.env.example` 里该行带行内注释，直接照抄会得到空值。
- 审批记录依赖 MongoDB（不可用时**拒绝写 ERP**，fail-closed）。本机方案不要打开 `APPROVAL_STORE_ALLOW_MEMORY`。

## 4. 启动 / 停止 / 查看状态

在 `ERP-AGENT-open-source` 目录下执行（PowerShell）：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start_local.ps1    # 启动全部服务（已在跑的会跳过）
powershell -ExecutionPolicy Bypass -File .\scripts\status_local.ps1   # 查看健康状态
powershell -ExecutionPolicy Bypass -File .\scripts\stop_local.ps1     # 停止本项目的进程
```

`start_local.ps1` 会按 MongoDB → MySQL → Spring Boot ERP → MCP → 后端 → 前端的顺序启动，逐个等端口就绪，然后打印访问地址。ERP 的 jar 不存在时会先执行 `mvn package -DskipTests`。服务日志写到 `logs\*.log`（Python 输出有缓冲，日志可能延迟出现）。

浏览器打开 **http://localhost:3000** 即可使用。后端健康检查：http://localhost:8000/health ，`components.mcp/mongo/sandbox` 都应为 `ok`。

## 5. 验证记录（本机实测）

| 验证 | 结果 |
|---|---|
| `/health` | `status=ok`；mcp、mongo、sandbox 均 ok |
| Agent 组装 | 23 个 MCP 工具 + 12 个自定义 + 3 个技能读取 = 38 个工具，3 个子 Agent，16 个中间件 |
| `scripts/smoke_procurement.py` | `SMOKE OK`：零件查询 + 拒绝不写 + 批准只写一笔，健康检查全 ok |
| `scripts/local_chat_check.py "你好"` | 真实 DeepSeek 调用成功（约 1.6–4 秒），SSE 返回 `done` |
| `scripts/local_chat_check.py "查询缺货零件"` | 真实调用 MCP 工具（3 次 tool 调用），返回库存数据与表格 |
| `scripts/local_hitl_check.py` | 批准前 ERP 未写入；带 `approval_id` 批准后**恰好新增一笔**订单 |
| 前端 | HTTP 200，标题「智能采购助手 - ERP Agent」，`/api/*` 反向代理到后端成功（经 3000 端口发起对话可用） |
| 审批中断 | 缺 `orderNumber` 时触发 `order_info_supplement` 补充信息中断；写操作触发 `hitl_approval`，风险等级「高风险」 |

辅助验证脚本（新增）：

```powershell
.venv\Scripts\python.exe scripts\local_chat_check.py "查询缺货零件"
.venv\Scripts\python.exe scripts\local_hitl_check.py
```

## 6. 已知限制与注意事项

1. **Turbopack 在本机不可用**：`next dev`（默认 Turbopack）启动时 Turbo 的 node worker 进程被系统拒绝（`os error 5`），页面 500。已在 `frontend/package.json` 增加 `dev:webpack`，启动脚本使用 `next dev --webpack`。需要 Turbopack 时可在普通终端自行尝试 `npm run dev`。
2. **没有 Docker 沙箱**：`SANDBOX_BACKEND=state`，代码执行保持关闭，不会在宿主机跑命令；但也没有容器级隔离。需要真沙箱时安装 Docker Desktop，改用 `docker-compose.docker-sandbox.yml`。
3. **ERP 数据在 MySQL**：`erp-server` 默认连接 `127.0.0.1:3306/motoparts_erp`（`root` / `123123`）。修改表结构后需要重新 `mvn package` 并重启 jar；演示数据只在表为空时写入，清空数据见第 7 节。
4. **MongoDB 无认证**：仅监听 `127.0.0.1`，仅供本机开发；数据在 `C:\mongodb\data`，重启机器需重新启动 mongod。
5. **端口占用**：3000/8000/9000/8081/3306/27017 任一被别的程序占用时，启动脚本会跳过并提示；停止脚本只会结束属于本项目 venv / jar / `C:\mongodb` / 前端 next 的进程，不会误杀无关进程。
6. **中文日志乱码**：`/health` 里 sandbox 的 `detail` 是 UTF-8 中文，在 GBK 控制台直接看会乱码，属显示问题。

## 7. 重新安装 / 重置

```powershell
# 重装后端依赖
uv pip install --python .venv\Scripts\python.exe -r requirements.lock

# 重装前端依赖
cd frontend; npm ci

# 清空本地 MongoDB 数据（会删除会话、记忆、审批记录）
powershell -ExecutionPolicy Bypass -File .\scripts\stop_local.ps1
Remove-Item -Recurse -Force C:\mongodb\data\*
```
