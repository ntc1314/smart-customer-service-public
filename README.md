# 智能客服系统 (Smart Customer Service)

## 项目介绍

智能客服系统是一套基于 Spring Cloud 微服务架构的企业级客户服务解决方案。系统集成了基于知识库检索的智能问答、实时在线对话、工单管理、客户管理和客服绩效分析等核心功能，帮助企业提升客户服务效率和质量。

系统采用前后端分离架构，后端基于 Spring Cloud Alibaba 微服务技术栈，前端基于 Vue 3 + Vite 构建。

## 技术架构

### 后端技术栈

| 技术 | 版本 | 说明 |
|------|------|------|
| Spring Boot | 3.0.13 | 基础框架 |
| Spring Cloud | 2022.0.3 | 微服务治理 |
| Spring Cloud Alibaba | 2022.0.0.0 | 阿里巴巴微服务组件 |
| Nacos | 2.2.3 | 服务注册与配置中心 |
| Spring Cloud Gateway | - | API 网关 |
| Sentinel | 1.8.8 | 流量控制与熔断降级 |
| OpenFeign | - | 声明式 HTTP 客户端（服务间调用） |
| MyBatis-Plus | 3.5.5 | ORM 持久层框架 |
| MySQL | 8.0 | 关系型数据库 |
| Redis | 7 | 缓存与消息中间件 |
| JWT (jjwt) | 0.12.5 | 身份认证 |
| WebSocket | - | 实时通信 |
| Java | 17 | 运行时版本 |

### 前端技术栈

| 技术 | 说明 |
|------|------|
| Vue 3 | 前端框架 |
| Vite | 构建工具 |
| Pinia | 状态管理 |
| Vue Router | 路由管理 |
| Axios | HTTP 请求 |
| WebSocket | 实时对话 |

### 基础设施

| 组件 | 说明 |
|------|------|
| Docker | 容器化部署 |
| Docker Compose | 服务编排 |
| Nginx | 反向代理与静态资源服务 |

## 模块说明

### 后端微服务模块

```
smart-customer-service/
├── common/                  # 公共模块（工具类、统一响应、异常处理）
├── service-gateway/         # API 网关（端口 8080）
│   ├── 路由转发与负载均衡
│   ├── JWT 鉴权全局过滤器
│   ├── Sentinel 流量控制与熔断
│   └── 跨域配置
├── service-auth/            # 认证服务（端口 8081）
│   ├── 用户登录/注册
│   ├── 用户管理（CRUD）
│   └── JWT Token 签发与验证
├── service-staff/           # 客服管理服务（端口 8082）
│   ├── 客服人员管理
│   ├── 在线状态管理
│   ├── 技能组管理
│   └── 绩效统计与分析
├── service-workorder/       # 工单管理服务（端口 8083）
│   ├── 工单创建与流转
│   ├── 工单状态管理
│   ├── 工单分配
│   └── 操作日志记录
├── service-customer/        # 客户管理服务（端口 8084）
│   ├── 客户信息管理
│   ├── 客户搜索
│   └── 客户来源管理
├── service-chat/            # 在线对话服务（端口 8085）
│   ├── WebSocket 实时聊天
│   ├── 会话管理
│   ├── 消息记录
│   └── 客服分配
├── service-ai/              # AI 智能客服服务（端口 8086，基于 TF-IDF 知识库检索）
│   ├── 智能问答（关键词匹配 + TF-IDF 余弦相似度）
│   ├── 知识库管理
│   ├── 意图记录统计
│   └── 转人工判断
└── frontend/                # Vue 3 前端
```

### 数据库设计

| 数据库 | 说明 |
|--------|------|
| `db_auth` | 系统用户表（`sys_user`） |
| `db_staff` | 客服人员表（`staff`）、客服绩效表（`staff_performance`） |
| `db_workorder` | 工单表（`work_order`）、工单操作日志表（`work_order_log`） |
| `db_customer` | 客户表（`customer`） |
| `db_chat` | 聊天会话表（`chat_session`）、聊天消息表（`chat_message`） |
| `db_ai` | 知识库表（`knowledge_base`）、意图识别记录表（`intent_record`） |

## 快速启动

### 环境要求

- Docker 20.10+
- Docker Compose 2.0+
- 至少 4GB 可用内存
- 至少 10GB 可用磁盘空间

### 启动步骤

**1. 克隆项目**

```bash
git clone <repository-url>
cd smart-customer-service
```

**2. 构建前端（可选，已有 dist 目录可跳过）**

```bash
cd frontend
npm install
npm run build
cd ..
```

**3. 一键启动所有服务**

```bash
docker-compose up -d
```

**4. 查看服务状态**

```bash
docker-compose ps
```

**5. 查看日志**

```bash
# 查看所有服务日志
docker-compose logs -f

# 查看指定服务日志
docker-compose logs -f service-gateway
```

**6. 停止所有服务**

```bash
docker-compose down
```

**7. 停止并清除数据卷**

```bash
docker-compose down -v
```

### 服务访问地址

| 服务 | 地址 | 说明 |
|------|------|------|
| 系统首页 | http://localhost | 前端页面 |
| API 网关 | http://localhost:8080 | 后端 API 入口 |
| Nacos 控制台 | http://localhost:8848/nacos | 服务注册中心 |
| Sentinel 控制台 | http://localhost:8858 | 流量监控面板 |
| MySQL | localhost:3306 | 数据库 |

## 默认账号信息

| 角色 | 用户名 | 密码 | 说明 |
|------|--------|------|------|
| 系统管理员 | admin | admin123 | 初始管理员账号（BCrypt 加密存储） |

> 管理员账号在数据库初始化时自动创建，密码使用 BCrypt 加密。

## API 接口列表

所有接口通过 API 网关统一入口访问：`http://localhost:8080`

### 认证服务 (`/auth`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| POST | `/auth/login` | 用户登录 | 否 |
| POST | `/auth/register` | 用户注册 | 否 |
| GET | `/auth/users` | 获取用户列表（分页） | 是 |
| GET | `/auth/users/{id}` | 获取用户详情 | 是 |
| POST | `/auth/users` | 新增用户 | 是 |
| PUT | `/auth/users/{id}` | 更新用户信息 | 是 |
| DELETE | `/auth/users/{id}` | 删除用户 | 是 |
| PUT | `/auth/users/{id}/password` | 修改密码 | 是 |
| PUT | `/auth/users/{id}/status` | 更新用户状态 | 是 |

### 客服管理 (`/staff`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| GET | `/staff` | 获取客服列表（分页） | 是 |
| GET | `/staff/{id}` | 获取客服详情 | 是 |
| POST | `/staff` | 新增客服 | 是 |
| PUT | `/staff/{id}` | 更新客服信息 | 是 |
| DELETE | `/staff/{id}` | 删除客服 | 是 |
| PUT | `/staff/{id}/online-status` | 更新在线状态 | 是 |
| PUT | `/staff/{id}/status` | 更新客服账号状态 | 是 |
| GET | `/staff/available` | 获取可用客服列表 | 是 |

### 客服绩效 (`/staff/performance`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| GET | `/staff/performance` | 分页查询绩效 | 是 |
| GET | `/staff/performance/{id}` | 获取绩效详情 | 是 |
| POST | `/staff/performance` | 新增绩效记录 | 是 |
| PUT | `/staff/performance/{id}` | 更新绩效记录 | 是 |
| DELETE | `/staff/performance/{id}` | 删除绩效记录 | 是 |
| GET | `/staff/performance/summary` | 获取绩效汇总 | 是 |
| GET | `/staff/performance/export` | 导出绩效报表 | 是 |

### 工单管理 (`/workorder`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| GET | `/workorder` | 分页查询工单列表 | 是 |
| GET | `/workorder/{id}` | 获取工单详情 | 是 |
| GET | `/workorder/no/{orderNo}` | 根据编号查询工单 | 是 |
| GET | `/workorder/customer/{customerId}` | 根据客户ID查询工单 | 是 |
| POST | `/workorder` | 创建工单 | 是 |
| PUT | `/workorder/{id}` | 更新工单 | 是 |
| DELETE | `/workorder/{id}` | 删除工单 | 是 |
| PUT | `/workorder/{id}/assign` | 分配工单 | 是 |
| PUT | `/workorder/{id}/status` | 工单状态变更 | 是 |
| PUT | `/workorder/{id}/resolve` | 解决工单 | 是 |
| PUT | `/workorder/{id}/close` | 关闭工单 | 是 |

### 工单日志 (`/workorder/log`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| GET | `/workorder/log/order/{orderId}` | 根据工单ID查询操作日志 | 是 |
| GET | `/workorder/log/{id}` | 获取日志详情 | 是 |
| POST | `/workorder/log` | 新增操作日志 | 是 |
| DELETE | `/workorder/log/{id}` | 删除操作日志 | 是 |

### 客户管理 (`/customer`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| GET | `/customer` | 分页查询客户列表 | 是 |
| GET | `/customer/{id}` | 获取客户详情 | 是 |
| GET | `/customer/phone/{phone}` | 根据手机号查询客户 | 是 |
| GET | `/customer/email/{email}` | 根据邮箱查询客户 | 是 |
| POST | `/customer` | 新增客户 | 是 |
| PUT | `/customer/{id}` | 更新客户信息 | 是 |
| DELETE | `/customer/{id}` | 删除客户 | 是 |
| GET | `/customer/search` | 搜索客户 | 是 |

### 在线对话 (`/chat`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| POST | `/chat/session` | 创建会话 | 是 |
| PUT | `/chat/session/{sessionId}/close` | 关闭会话 | 是 |
| PUT | `/chat/session/{sessionId}/assign` | 分配客服 | 是 |
| GET | `/chat/session/{sessionId}` | 获取会话详情 | 是 |
| GET | `/chat/session` | 获取会话列表（分页） | 是 |
| GET | `/chat/session/customer/{customerId}` | 获取客户的会话列表 | 是 |
| GET | `/chat/session/staff/{staffId}` | 获取客服的会话列表 | 是 |
| GET | `/chat/session/active/count` | 获取活跃会话数 | 是 |
| GET | `/chat/message/{sessionId}` | 获取历史消息 | 是 |
| GET | `/chat/message/{sessionId}/recent` | 获取最近N条消息 | 是 |
| POST | `/chat/message` | 发送消息（REST） | 是 |
| PUT | `/chat/message/{id}/recall` | 撤回自己发送的消息 | 是 |
| DELETE | `/chat/message/{id}` | 删除消息（管理员/客服） | 是 |

**WebSocket 实时对话**

| 协议 | 路径 | 说明 |
|------|------|------|
| WebSocket | `ws://localhost:8085/ws/chat?userId={userId}` | 实时聊天连接 |

### AI 智能客服 (`/ai`)

> AI 问答基于关键词匹配 + TF-IDF 余弦相似度的知识库检索实现；当知识库命中率不足时会触发大模型兜底（可运行时配置，见「AI 配置」一节）。

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| POST | `/ai/chat` | AI 处理消息（白名单） | 否 |
| GET | `/ai/intent/records` | 分页查询识别记录 | 是 |
| GET | `/ai/intent/records/{sessionId}` | 获取会话识别记录 | 是 |
| GET | `/ai/intent/records/detail/{id}` | 获取识别记录详情 | 是 |
| GET | `/ai/intent/transfer-stats` | 获取转人工统计 | 是 |

### 知识库管理 (`/ai/knowledge`)

| 方法 | 路径 | 说明 | 是否需要认证 |
|------|------|------|:---:|
| GET | `/ai/knowledge` | 分页查询知识库 | 是 |
| GET | `/ai/knowledge/{id}` | 获取知识条目 | 是 |
| POST | `/ai/knowledge` | 新增知识条目 | 是 |
| PUT | `/ai/knowledge/{id}` | 更新知识条目 | 是 |
| DELETE | `/ai/knowledge/{id}` | 删除知识条目 | 是 |
| POST | `/ai/knowledge/batch-import` | 批量导入 | 是 |
| GET | `/ai/knowledge/export` | 导出知识库 | 是 |
| GET | `/ai/knowledge/category-stats` | 分类统计 | 是 |

### 通用响应格式

```json
{
    "code": 200,
    "message": "操作成功",
    "data": { }
}
```

## 目录结构

```
smart-customer-service/
├── docker-compose.yml          # Docker Compose 编排文件
├── nginx.conf                  # Nginx 配置文件
├── README.md                   # 项目说明文档
├── pom.xml                     # Maven 父 POM
├── .gitignore                  # Git 忽略配置
│
├── sql/                        # 数据库脚本
│   └── init.sql                # 初始化脚本（6个数据库 + 初始数据）
│
├── common/                     # 公共模块
│   ├── pom.xml
│   └── src/main/java/com/smart/common/
│       ├── config/            # 通用配置（跨域、MyBatis-Plus）
│       ├── constant/           # 常量定义
│       ├── exception/          # 异常处理（业务异常、全局异常）
│       ├── utils/              # 工具类（JWT 等）
│       └── vo/                 # 视图对象（Result、PageResult）
│
├── service-gateway/            # API 网关
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/gateway/
│       ├── config/             # 跨域配置、Sentinel 配置
│       ├── filter/             # JWT 鉴权过滤器
│       └── fallback/           # 熔断降级处理
│
├── service-auth/               # 认证服务
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/auth/
│       ├── config/             # Spring Security 配置
│       ├── controller/        # 认证控制器
│       ├── entity/             # 用户实体
│       ├── mapper/             # MyBatis Mapper
│       └── service/           # 认证业务逻辑
│
├── service-staff/              # 客服管理服务
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/staff/
│       ├── controller/         # 客服管理、绩效管理控制器
│       ├── entity/             # 客服、绩效实体
│       ├── feign/              # Feign 远程调用客户端
│       ├── mapper/             # MyBatis Mapper
│       └── service/            # 业务逻辑
│
├── service-workorder/          # 工单管理服务
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/workorder/
│       ├── controller/         # 工单管理、日志控制器
│       ├── entity/             # 工单、日志实体
│       ├── feign/              # Feign 远程调用客户端
│       ├── mapper/             # MyBatis Mapper
│       └── service/            # 业务逻辑
│
├── service-customer/           # 客户管理服务
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/customer/
│       ├── controller/        # 客户管理控制器
│       ├── entity/             # 客户实体
│       ├── mapper/             # MyBatis Mapper
│       └── service/            # 业务逻辑
│
├── service-chat/               # 在线对话服务
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/chat/
│       ├── config/             # WebSocket 配置
│       ├── controller/         # 会话、消息控制器
│       ├── entity/             # 会话、消息实体
│       ├── mapper/             # MyBatis Mapper
│       ├── service/            # 业务逻辑
│       └── websocket/          # WebSocket 处理器
│
├── service-ai/                 # AI 智能客服服务
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/smart/ai/
│       ├── controller/         # AI 聊天、知识库控制器
│       ├── entity/             # 意图记录、知识库实体
│       ├── feign/              # Feign 远程调用客户端
│       ├── mapper/             # MyBatis Mapper
│       └── service/            # 业务逻辑
│
└── frontend/                   # Vue 3 前端
    ├── index.html
    ├── package.json
    ├── vite.config.js
    └── src/
        ├── main.js            # 入口文件
        ├── App.vue             # 根组件
        ├── api/                # API 请求模块
        ├── assets/             # 静态资源
        ├── router/             # 路由配置
        ├── stores/             # Pinia 状态管理
        ├── utils/              # 工具类（WebSocket 等）
        └── views/              # 页面视图
            ├── dashboard/      # 仪表盘
            ├── login/          # 登录页
            ├── layout/         # 布局组件
            ├── staff/          # 客服管理
            ├── workorder/      # 工单管理
            ├── customer/       # 客户管理
            ├── chat/           # 在线对话
            └── ai/             # AI 知识库
```

## 架构说明

```
                    ┌─────────┐
                    │  浏览器   │
                    └────┬────┘
                         │
                    ┌────▼────┐
                    │  Nginx  │ :80
                    │ (前端 +  │
                    │ 反向代理)│
                    └────┬────┘
                         │ /api/*
                    ┌────▼──────────┐
                    │  API Gateway  │ :8080
                    │  (路由/鉴权/   │
                    │   限流/熔断)   │
                    └──┬──┬──┬──┬──┬──┬──┘
              ┌──────┘  │  │  │  │  └──────┐
         ┌────▼───┐ ┌──▼─┐┌▼──┐┌▼──┐┌▼──┐ ┌▼───────┐
         │  Auth  │ │Staff││WO ││Cust││Chat│ │  AI    │
         │ :8081  │ │:8082││8083││8084││8085│ │ :8086  │
         └───┬────┘ └──┬──┘└─┬──┘└─┬──┘└─┬──┘ └──┬────┘
             │         │    │    │     │       │
        ┌────▼─────────▼────▼────▼─────▼───────▼────┐
        │              Nacos :8848                  │
        │         (服务注册/配置中心)                  │
        └────────────────────┬───────────────────────┘
                             │
          ┌──────────────────┼──────────────────┐
     ┌────▼────┐        ┌────▼────┐       ┌──────▼───┐
     │  MySQL  │        │  Redis  │       │ Sentinel │
     │  :3306  │        │  :6379  │       │  :8858   │
     └─────────┘        └─────────┘       └──────────┘
```

## 核心创新点（I1 ~ I8）

| 编号 | 名称 | 关键实现 | 位置 |
|------|------|---------|------|
| **I1** | 排队优先级打分 | `waitSeconds×1.0 + vipLevel×60`，VIP 等级钳制在 `[0,3]`；`computeQueueScore` 纯函数可单测 | `ChatSessionServiceImpl` |
| **I2** | 客服动态负载均衡 | 可用客服 4 条件筛选（启用+在线+心跳未过期+未满）；`computeLoadWeight=(1/平均首响)×满意度`，`resp≤0` 取 30 兜底 | `StaffServiceImpl` |
| **I3** | 混合检索 RAG | TF-IDF 向量索引（启动预构建 + Redis 共享，召回阈值 0.1）→ LLM Rerank 精排 → LLM 生成；关键词精确命中优先，评测准确率 84.2% | `service-ai/retrieval` |
| **I4** | 多轮对话上下文 | `ctx:{sessionId}` Redis List 保留最近 5 轮（TTL 30 分钟）；召回为空但有历史时交 LLM 结合上下文解析指代 | `ConversationContextService` |
| **I5** | 意图识别自动转人工 | 显式转接指令命中即转 + 连续 2 次负面意图达阈值自动转 + **最终置信度 <0.3 自动转人工**；含误判率统计接口 | `IntentTransferService` / `AiServiceImpl` |
| **I6** | 会话计数一致性 | Redis Hash 重试队列 + SETNX 分布式锁（多实例仅一个消费）+ 每小时全量核对告警 | `StaffCountSyncService` |
| **I7** | 绩效实时看板 | 聚合接待总数/今日接待/平均首响/满意度 4 指标 + 客服排行，经 WebSocket 定时推送 | `PerformanceDashboardService` |
| **I8** | 客户情绪识别 | L0 强度符号 + L1 情感词典（主路径零 LLM、毫秒级）+ L2 LLM 兜底；连续 2 次消极触发 `EMOTION_ALERT`（60s 防抖） | `EmotionAnalysisService` |

## 可观测性

| 能力 | 组件 | 访问地址 | 说明 |
|------|------|---------|------|
| 链路追踪 | Micrometer Tracing + Zipkin | http://localhost:19411 | 7 服务 + 网关调用链打通，日志含 `traceId` |
| 集中日志 | promtail → Loki → Grafana | http://localhost:13000 | 看板「SCS 集中日志看板」：实时日志流、按容器日志量趋势、错误日志明细；账号 admin/admin123 |
| 流量治理 | Sentinel | http://localhost:18858 | 限流 / 熔断 / 降级规则 |
| 健康检查 | Spring Boot Actuator | 各服务 `/actuator/health` | 容器 healthcheck 依据，全部 `healthy` |

## 服务与端口总览

| 服务 | 容器内端口 | 宿主端口 | 服务 | 容器内端口 | 宿主端口 |
|------|-----------|---------|------|-----------|---------|
| nginx（前端） | 80 | 18000 | MySQL | 3306 | 13390 |
| gateway | 8080 | 18080 | Redis | 6379 | 16380 |
| auth | 8081 | - | Nacos | 8848 / 9848 | 18848 / 18849 |
| staff | 8082 | - | Sentinel | 8858 | 18858 |
| workorder | 8083 | - | Zipkin | 9411 | 19411 |
| customer | 8084 | - | Loki | 3100 | 13100 |
| chat | 8085 | - | Grafana | 3000 | 13000 |
| ai | 8086 | - | - | - | - |

> 说明：业务服务仅在容器网络内暴露，所有外部流量统一经 nginx（`/api` → 网关）进入。

## 关于文档

仓库仅包含可运行代码、数据库脚本与部署配置。需求规格、系统设计、测试报告等校内交付文档不随仓库公开。

## 版本与归档

- **版本**：v1.0.0
- **技术栈版本**：Spring Boot 3.0.13 / Spring Cloud 2022.0.3 / Spring Cloud Alibaba 2022.0.0.0 / MyBatis-Plus 3.5.5 / JDK 17
- **部署形态**：Docker Compose 编排 16 个容器（7 业务服务 + 网关 + nginx + MySQL + Redis + Nacos + Sentinel + Zipkin + Loki + promtail + Grafana）
- **归档日期**：2026-09-12
- **状态**：功能链路闭环，容器全部 healthy

## License

MIT
