# AI Report Bot Backend

钉钉 AI 使用报备机器人的 Spring Boot 后端。

## 当前包含

- 钉钉 Stream 消息接收（默认启用，必须配置真实钉钉凭证）
- 自然语言报备：大模型自动提取 AI 工具、使用事项和使用场景，用户确认后报备
- 缺失信息引导：机器人仅追问缺少的报备字段，并支持修改/取消
- 专用报备会话：用户首次与机器人交互即进入报备状态，无关内容只做引导、不写入草稿
- 报备、会话、通知数据持久化
- 钉钉通讯录主管逐级路由
- 主管单聊通知
- 高风险报备暂不上传附件，OA 审批先提交空附件
- 报备记录分页、筛选和详情 REST API
- H2 本地开发配置和 PostgreSQL 生产配置

## 本地启动

应用不再提供模拟钉钉实现。启动前必须配置真实钉钉凭证；数据库默认使用文件型 H2：

```bash
./mvnw spring-boot:run
```

Windows PowerShell / CMD：

```powershell
.\mvnw.cmd spring-boot:run
```

健康检查：`GET http://localhost:8081/actuator/health`

报备列表：`GET http://localhost:8081/api/filings`

## 前端接口

- `GET /api/filings`：分页查询，可传 `reporterName`、`departmentName`、`notifyStatus`、`startDate`、`endDate`、`page`、`size`
- `GET /api/filings/{id}`：查看报备详情和主管通知记录
- `POST /api/notifications/{id}/retry`：手动重试一条失败通知

日期格式为 `yyyy-MM-dd`，例如：

```text
GET /api/filings?reporterName=张三&startDate=2026-08-01&endDate=2026-08-31&page=0&size=20
```

## 启用钉钉

在 PowerShell 当前窗口设置：

```powershell
$env:DINGTALK_ENABLED="true"
$env:DINGTALK_CLIENT_ID="实际ClientID"
$env:DINGTALK_CLIENT_SECRET="实际ClientSecret"
$env:DINGTALK_ROBOT_CODE="实际RobotCode"
$env:DINGTALK_OA_FORM_URL="https://your-oa.example/form?filingNo={filingNo}"
$env:DINGTALK_FALLBACK_SUPERVISORS="兜底管理员userId"
```

当前高风险 OA 不上传附件，附件字段提交空数组。后续恢复附件功能时，再接入钉钉 H5/小程序的 `uploadAttachmentToDingTalk` 流程。

不要把真实密钥写入 `application.yml`、Vue 项目或 Git。

`DINGTALK_ROBOT_CODE` 通常与应用的 ClientID 相同，但请以钉钉开发者后台机器人配置页显示的 RobotCode 为准。应用还需要开通通讯录用户、部门读取权限以及机器人单聊消息权限。

高风险报备会向员工发送 `DINGTALK_OA_FORM_URL` 配置的 OA 模板入口（支持 `{filingNo}` 占位符），员工在 OA 中填写并提交后，由 OA 回调 `POST /oa/callback`（传入 `filingNo`、`processInstanceId`、`status=SUBMITTED`）将报备标记为完成。

## 配置大模型

大模型使用兼容 OpenAI Chat Completions 的接口。项目已创建本地独立配置文件
`src/main/resources/application-llm.yml`（Git 已忽略），填写 `base-url`、`api-key`、`model`，然后将
`enabled` 改为 `true`。GPT-5 系列建议设置 `api-mode: responses`；仅支持旧式
Chat Completions 的网关可设置为 `chat-completions`。例如服务商接口为
`https://example.com/v1/responses` 时，
`base-url` 填写 `https://example.com/v1`。

未启用、调用超时或响应格式异常时，机器人会明确提示识别失败，并且不会把本次消息
写入报备草稿。真实 API Key 不要提交到 Git；生产环境建议通过部署系统生成该配置文件
或注入外部配置。

如果日志出现 `ResourceAccessException` / `Read timed out`，说明 TCP 连接已建立，
但上游在 `llm.timeout` 内没有返回响应。先从运行应用的同一台机器检查地址和端口：

```powershell
Test-NetConnection 192.168.11.233 -Port 23000
```

确认网关实际支持的路径、模型名和 API 模式（`responses` 或 `chat-completions`）。
`base-url` 应填写到 `/v1`，程序会自动追加对应路径；例如不要把 `/responses` 再写进
`base-url`。模型首次加载或本地推理较慢时，将 `LLM_TIMEOUT` 调大，例如 `60s` 或 `120s`。

## 使用 PostgreSQL

```powershell
$env:SPRING_PROFILES_ACTIVE="postgresql"
$env:POSTGRES_URL="jdbc:postgresql://127.0.0.1:5432/ai_report_bot"
$env:POSTGRES_USERNAME="postgres"
$env:POSTGRES_PASSWORD="实际密码"
```

首次使用时先在 PostgreSQL 中创建数据库：

```sql
CREATE DATABASE ai_report_bot WITH ENCODING 'UTF8';
```

应用启动时 Flyway 会自动创建业务表。

## 管理 API 鉴权

生产环境设置 `ADMIN_API_KEY`，前端请求 `/api/**` 时携带：

```http
X-Admin-Key: 配置的值
```

本地未配置时不校验，便于联调。
