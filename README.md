# erpAgents — ERP 智能采购助手

基于 DeepAgent + LangGraph + MCP 协议的摩托车零部件采购智能助手，遵循 **Harness Engineering** 架构思想（Planning → Executing → Review → Result）。

## 项目简介

erpAgents 是面向摩托车零部件采购场景的 AI Agent 系统。主 Agent 通过 MCP 工具操作 Spring Boot ERP，完成供应商管理、零部件查询、采购订单创建与审批、库存预警与出入库等业务；同时支持图表/文档生成、技能扩展、三层记忆和人工审批闭环。

### 核心能力

- **采购业务**：供应商查询/创建/停用、零部件查询/创建、采购订单创建/修改/状态流转、采购统计、库存查询/预警/盘点/出入库。
- **人工审批（HITL）**：写 ERP 工具在参数校验通过后中断等待人工确认；审批通过后携带审批 ID 执行，拒绝则不写入。
- **幂等写入**：审批 ID + 参数摘要唯一约束，重复提交返回首次结果，避免重复创建订单或重复扣减库存。
- **混合评审（Review）**：规则/模型路由决定是否启用 rubric，执行阶段出现写操作、工具报错、多来源等信号时自动升级审查；评分器不通过时自动打回模型重做。
- **三层记忆**：HOT 对话摘要、WARM 用户偏好、COLD 情节归档，按用户隔离存储并控制注入长度。
- **Skills 扩展**：支持基础技能与用户技能，按需渐进披露，避免技能目录占满上下文。
- **沙箱执行**：Docker 隔离环境执行图表、文档和技能脚本；支持预热池、健康检查、熔断和自动重建。
- **流式界面**：SSE 推送阶段、工具调用、审批中断、评审结果，前端实时展示并支持行内修改订单后确认。

## 系统架构

```
用户浏览器 (:3000)
        │ HTTP / SSE
        ▼
FastAPI 后端 (:8000)
  ├─ LangGraph Agent（主 Agent + 子 Agent）
  ├─ 中间件栈（审批/记忆/评审/沙箱/限制）
  └─ MCP Client
        │ SSE
        ▼
FastMCP Server (:9000)
  └─ 23 个 ERP 工具（查询 + 写入审批）
        │ HTTP
        ▼
Spring Boot ERP (:8081) ── MySQL (:3306)
MongoDB (:27017) ── 对话记录 / 审批 / 幂等 / 记忆
Docker 沙箱 ── 代码执行（可选，默认 state 模式）
```

### 技术栈

| 模块 | 技术 |
|---|---|
| Agent 编排 | Python 3.12、DeepAgents、LangGraph、LangChain |
| 模型 | DeepSeek / 兼容 OpenAI 接口的模型 |
| 工具协议 | FastMCP、MCP SSE |
| 后端 API | FastAPI、Uvicorn |
| 前端 | Next.js 16、React 19、TypeScript、Tailwind CSS 4 |
| ERP 后端 | Java 21、Spring Boot 3.5、Spring Data JPA |
| 数据库 | MySQL 8（业务数据）、MongoDB（会话与审批状态） |
| 沙箱 | Docker SDK、seccomp、只读根文件系统、资源限制 |

## 目录结构

```text
ERP-AGENT-open-source/
├── src/
│   ├── agent/               # Agent 组装、Harness 状态机、路由、记忆、工具、中间件
│   ├── api_view/            # FastAPI 入口与 SSE 对话接口
│   ├── mcp_server/          # FastMCP Server 与 23 个 ERP 工具
│   ├── skills/              # 技能定义
│   └── test/                # 单元测试
├── erp-server/              # Spring Boot ERP（供应商/零部件/订单/库存）
├── frontend/                # Next.js Web 界面
├── evals/                   # 业务与路由评测
├── tests/                   # 集成测试
├── scripts/                 # 本地启动、停止、健康检查、冒烟脚本
├── docs/                    # 架构与专项文档
├── docker-compose.yml       # MySQL + ERP + MongoDB + MCP + 后端 + 前端
└── docker-compose.docker-sandbox.yml  # 可选：启用真 Docker 沙箱
```

## 快速开始

### 环境要求

- Python 3.12+
- Node.js 20+ 与 npm
- Java 21、Maven 3.9+
- MySQL 8（默认 `root` / `123123`，库名 `motoparts_erp`）
- MongoDB（默认 `mongodb://localhost:27017`）

### 1. 安装依赖

```bash
# Python
python -m venv .venv
.venv\Scripts\pip install -r requirements.lock

# 前端
cd frontend
npm install
cd ..
```

### 2. 配置环境变量

复制 `.env.example` 为 `.env`，至少填写：

```env
DEEPSEEK_API_KEY=sk-your-api-key
LLM_MODEL=deepseek-flash
LLM_BASE_URL=https://api.deepseek.com

MONGODB_URI=mongodb://localhost:27017

ERP_BASE_URL=http://127.0.0.1:8081
MCP_SERVER_URL=http://127.0.0.1:9000

# 无 Docker 时使用进程内状态后端（不提供容器隔离）
SANDBOX_BACKEND=state
```

### 3. 启动项目

确保 MySQL 服务已启动，然后运行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start_local.ps1
```

脚本会依次启动 MongoDB、Spring Boot ERP（:8081）、MCP Server（:9000）、后端 API（:8000）和前端（:3000），日志输出到 `logs/`。

也可以手动启动：

```powershell
# 1) MongoDB
mongod --dbpath C:\mongodb\data --bind_ip 127.0.0.1 --port 27017

# 2) Spring Boot ERP（首次启动自动建表并写入演示数据）
cd erp-server
mvn -q package -DskipTests
java -jar target\erp-server.jar

# 3) MCP Server
python -m src.mcp_server.server_main

# 4) 后端 API
python -m src.api_view.web_main

# 5) 前端
cd frontend
npm run build
npm run start
```

### 4. 访问地址

| 服务 | 地址 | 说明 |
|---|---|---|
| 前端 | http://localhost:3000 | Web 对话界面 |
| 后端 | http://localhost:8000 | API；健康检查 `/health` |
| MCP | http://localhost:9000 | MCP SSE |
| ERP | http://localhost:8081 | Spring Boot ERP；健康检查 `/health` |
| MySQL | 127.0.0.1:3306 | `root` / `123123`，数据库 `motoparts_erp` |
| MongoDB | 127.0.0.1:27017 | 会话、审批、幂等、记忆 |

### 5. Docker Compose 部署

```bash
docker compose up -d --build
```

默认 `SANDBOX_BACKEND=state`，不挂载 Docker socket。需要真正 Docker 沙箱时：

```bash
docker compose -f docker-compose.yml -f docker-compose.docker-sandbox.yml up -d --build
```

> 挂载 `/var/run/docker.sock` 会让后端进程拥有接近宿主机的 Docker 权限，仅建议在可信开发机使用。

## 核心机制

### Harness 四阶段

1. **Planning**：分析任务、制定计划与 todo。
2. **Executing**：调用 MCP/自定义工具、委派子 Agent、在沙箱执行代码。
3. **Review**：按任务 rubric 由独立评分器审查结果，不通过可打回模型重做。
4. **Result**：输出最终答复并完成本轮状态流转。

### 中间件栈

项目在 DeepAgents 内置中间件之上叠加了自定义中间件：

| 中间件 | 作用 |
|---|---|
| `WriteApprovalMiddleware` | 写工具参数校验、注入审批 ID |
| `SandboxHealthMiddleware` | 沙箱健康检查、自动重建与重新引导 |
| `HarnessPhaseMiddleware` | 阶段状态机、混合评审路由、rubric 注入 |
| `ContextInjectionMiddleware` | 注入用户上下文 |
| `WarmMemoryMiddleware` | 注入 WARM 用户偏好 |
| `ProgressiveSkillsMiddleware` | 技能目录渐进披露 |
| `SkillsSyncMiddleware` / `UserSkillsRestoreMiddleware` | 技能同步与恢复 |
| `ToolsSummarizationMiddleware` | 工具摘要监控 |
| `MemoryUpdateMiddleware` / `MemoryConsolidationMiddleware` | 偏好提取、情节归档与遗忘 |
| `SandboxCircuitBreakerMiddleware` | 沙箱调用熔断 |
| `SafeRubricMiddleware` / `ReviewExecutionGate` | 结果评审与执行后升级审查 |
| `ModelCallLimitMiddleware` / `ToolCallLimitMiddleware` | 模型与工具调用上限 |

### 写操作审批与幂等

- 写工具：`supplier_create`、`supplier_update_status`、`part_create`、`order_create`、`order_update`、`order_update_status`、`inventory_inbound`、`inventory_outbound`。
- 校验通过后生成审批请求并中断，用户确认后通过 `/api/chat/resume` 恢复执行。
- 每次执行使用审批 ID 作为幂等键，写入结果持久化到 MongoDB；重复审批恢复返回首次结果。
- 订单金额必须与明细 `quantity × unitPrice` 合计一致（误差 ≤ 0.01）。

### MCP 工具

MCP Server 暴露 23 个 ERP 工具：

- 供应商：`supplier_query`、`supplier_page`、`supplier_get`、`supplier_create`、`supplier_update_status`
- 零部件：`part_query`、`part_search`、`part_by_supplier`、`part_page`、`part_create`
- 订单：`order_create`、`order_update`、`order_page`、`order_get`、`order_search_details`、`order_statistics`、`order_update_status`
- 库存：`inventory_warning`、`inventory_page`、`inventory_check`、`inventory_get`、`inventory_inbound`、`inventory_outbound`

### Spring Boot ERP

`erp-server/` 提供与 MCP 契约一致的 REST API，统一返回 `{code, message, data}` 结构，数据持久化在 MySQL：

- 供应商：`/api/suppliers/*`
- 零部件：`/api/parts/*`
- 订单：`/api/orders/*`
- 库存：`/api/inventory/*`

首次启动（`ERP_SEED_ENABLED=true`）会自动建表并写入演示供应商、零部件和库存数据。数据库连接可通过 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD` 覆盖。

## 测试

```bash
# Python 单元与记忆测试
python scripts/run_tests.py

# Spring Boot 测试（H2）
mvn -f erp-server/pom.xml verify

# 前端类型检查与构建
cd frontend
npm run lint
npm run build
```

本地采购冒烟：

```bash
python scripts/smoke_procurement.py
```

## 相关文档

- [Windows 本地部署说明](SETUP_WINDOWS.md)
- [WSL 启动说明](WSL_START.md)

## 许可证

[MIT License](LICENSE)
