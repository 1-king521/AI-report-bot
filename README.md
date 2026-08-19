# AI Report Bot Backend

钉钉 AI 使用报备机器人的 Spring Boot 后端。

## 当前包含

- 钉钉 Stream 消息接收（默认关闭，配置凭证后启用）
- 固定对话：AI 工具 → 使用事项 → 确认/修改/取消
- 报备、会话、通知数据持久化
- 钉钉通讯录主管逐级路由
- 主管单聊通知
- 报备记录分页、筛选和详情 REST API
- H2 本地开发配置和 PostgreSQL 生产配置

## 本地启动

默认不连接钉钉，使用文件型 H2：

```bash
./mvnw spring-boot:run
```

Windows PowerShell / CMD：

```powershell
.\mvnw.cmd spring-boot:run
```

健康检查：`GET http://localhost:8080/actuator/health`

报备列表：`GET http://localhost:8080/api/filings`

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
$env:DINGTALK_FALLBACK_SUPERVISORS="兜底管理员userId"
```

不要把真实密钥写入 `application.yml`、Vue 项目或 Git。

`DINGTALK_ROBOT_CODE` 通常与应用的 ClientID 相同，但请以钉钉开发者后台机器人配置页显示的 RobotCode 为准。应用还需要开通通讯录用户、部门读取权限以及机器人单聊消息权限。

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
