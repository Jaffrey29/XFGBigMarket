# 部署排障实录：本地 JUnit 连远端 MySQL 与 SSH 端口转发

> 面试素材，基于真实排障过程整理，可用 STAR 法则直接讲述。  
> 场景：**大营销 big-market** 第 2 节持久化；人在**珀斯**，MySQL 在**国内服务器**；校园网需经 **Termius SSH** 转发。

---

## STAR 面试口述版

### Situation（背景）

- 在本地跑 `AwardDaoTest` / `AwardRepositoryDomainTest`（`@SpringBootTest` + MyBatis + HikariCP），`application-dev.yml` 使用 `jdbc:mysql://127.0.0.1:3306/big_market`（典型本地开发写法）。
- 实际数据库在远端服务器上；本机不直连公网 MySQL 端口，而是通过 **Termius Local Port Forwarding** 把「本机某端口」映射到「服务器上的 MySQL 端口」。
- 同时本机可能装有 **本地 MySQL**，占用 **3306**，与隧道「抢端口」或导致连错库。

### Task（任务）

让集成测试稳定连上**正确的** MySQL，打出与教案一致的奖品 JSON，并理清 **JUnit 与 Postman** 的测试边界。

### Action（行动）

按 **「隧道是否活着 → 转发的是不是 MySQL 端口 → 本机端口是否冲突 → JDBC 端口是否与隧道一致 → 账号是否对上」** 逐层收窄。

#### 第一层：隧道未建立（Termius 未运行 / 未连接）

**现象**：`MyBatisSystemException` / 连接类异常，或 `Connection refused`。

**根因**：没有 SSH 会话时，**不存在** 本机到远端的转发，`127.0.0.1:3306` 上可能根本没有你的远端 MySQL。

**结论**：跑持久化集成测试前，**必须先登录 Termius 并保持转发规则处于激活状态**。

---

#### 第二层：误把 Redis / phpMyAdmin 当成「数据库通道」

**现象**：已开 Termius，但只启了 **Redis**、**phpMyAdmin** 等转发，测试仍失败。

**根因**：

- **JUnit → Spring → JDBC** 走的是 **MySQL 协议、目标端口必须是 MySQL 监听端口**（常见 3306，或服务器上映射的 **13306** 等）。
- **phpMyAdmin** 是 **HTTP 网页**（如本机 8899），**不能替代** JDBC 去连 MySQL。
- **Redis** 与本次 **SQL 查询奖品表** 无关。

**结论**：为跑 `IAwardDao` 相关测试，必须在 Termius 里配置 **MySQL 专用** 的 Local Port Forwarding，而不是只开别的服务。

---

#### 第三层：`Access denied for user 'root'@'localhost'`

**现象**：异常已进到 MySQL 认证阶段，提示 **拒绝用户 root**。

**可能根因**（二选一或叠加）：

1. **连到的不是远端库**：本机 **3306** 上跑着**另一套** MySQL（例如本机安装的实例），密码与 `application-dev.yml` 里写的 `123456` 不一致 → **Access denied**。
2. **连到的是远端库**：账号密码与远端真实 `root`（或业务账号）不一致。

**结论**：用 **`Caused by:` 最内层** 区分是「拒绝连接」还是「拒绝账号」；**Access denied** 优先核对 **到底连的是哪台 MySQL** 以及 **用户名密码**。

---

#### 第四层：本机 Local Port `3306` —— `permission denied`

**现象**：Termius 日志类似：

`Local Port-Forwarding can not start listening on "127.0.0.1":"3306": permission denied`

**根因（常见）**：Windows 上 **3306 已被占用**（多为本机 MySQL），Termius **无法再绑定** 本机 3306。部分客户端将该失败显示为 `permission denied`。

**验证（Windows PowerShell）**：

```powershell
netstat -ano | findstr :3306
```

若存在 `LISTENING`，说明本机该端口已被占用。

**修复**：

- **推荐**：Termius **Local port** 改为空闲端口（如 **13306**），**Destination** 仍为服务器上 MySQL 真实监听地址（如 `127.0.0.1:13306` 或 `:3306`，以服务器实际为准）。
- **同步修改** `application-dev.yml` 中 JDBC URL 端口为 **本机 Local port**（例如 `127.0.0.1:13306`），而不是远端端口数字的简单照搬——**应用只认「连本机哪个口进隧道」**。

**关键概念**：

| 项 | 含义 |
|----|------|
| **Local port** | 你自己电脑上 Termius **监听**的端口，须未被占用。 |
| **Destination port** | **SSH 落地那台机器上** MySQL 监听的端口，与 Local port **无必须相等关系**。 |

---

#### 第五层（可选）：Mapper XML 结构问题

**现象**：`MyBatisSystemException` / 解析异常。

**根因（本次遇到过）**：在 `</mapper>` **闭合之后**再堆大段 `<!-- -->` 或杂项，部分环境下 **XML 解析**不稳定。

**修复**：教学注释写在 `<mapper>` **内部**，文件以 **`</mapper>` 收尾**，保证 well-formed。

---

#### 认知补强：JUnit 与 Postman

| | **JUnit `@SpringBootTest`** | **Postman** |
|---|---------------------------|-------------|
| 入口 | 注入 **Bean**（DAO / Repository），可走 **非 HTTP** 路径 | **HTTP** 调 Controller |
| 典型用途 | 验 **持久化、装配、MyBatis** | 验 **接口契约、联调** |
| 与隧道关系 | JDBC 连 **yml 里写的 host:port**（经隧道即本机 Local port） | 连 **后端 HTTP 端口**（另一条转发规则） |

**结论**：本次排障属于 **JUnit + JDBC** 链；只开 Redis/phpMyAdmin **解决不了** MySQL 连通性。

### Result（结果）

- Termius **MySQL 转发**：本机 **13306** → 远端 **127.0.0.1:13306**（示例，以实际为准）。
- `application-dev.yml` 中 URL 与 **本机 Local port** 一致。
- `AwardDaoTest` / `AwardRepositoryDomainTest` 通过，控制台输出奖品 **JSON**，HikariCP 正常 shutdown。

---

## 命令与配置逐字段解析

### `netstat -ano | findstr :3306`

| 字段 | 含义 |
|------|------|
| `netstat` | 查看本机网络连接与监听端口 |
| `-a` | 显示所有连接和监听端口 |
| `-n` | 数字形式显示地址和端口 |
| `-o` | 显示拥有该连接的 **PID** |
| `\|` | 管道，将输出交给下一条命令 |
| `findstr :3306` | 只保留包含 `:3306` 的行 |

**用途**：确认本机 **3306 是否已被占用**，解释 Termius 无法监听 3306 的原因。

---

### JDBC URL：`jdbc:mysql://127.0.0.1:13306/big_market?...`

| 片段 | 含义 |
|------|------|
| `jdbc:mysql://` | MySQL JDBC 协议前缀 |
| `127.0.0.1` | **本机回环**；配合端口转发时表示「进 Termius 在本机开的洞」 |
| `13306` | **必须与 Termius Local port 一致**（示例） |
| `/big_market` | 库名 |
| `?` 后参数 | 编码、时区、SSL、自动重连等，按环境调整 |

**注意**：`serverTimezone=UTC` 等与「人在珀斯」无关，只影响 **JVM 与 MySQL 会话的时区约定**；排障时优先保证 **端口与账号** 正确。

---

### Termius Local Port Forwarding（逻辑式）

```
本机应用 → 127.0.0.1:LocalPort → SSH 隧道 → 服务器上 DestinationHost:DestinationPort（MySQL）
```

- **LocalPort**：本机未被占用的端口（冲突时从 3306 改为 13306）。
- **DestinationPort**：服务器上 `mysqld` 实际监听端口（用 `ss`/`netstat` 在服务器上确认）。

---

## 排查思路总结（方法论）

```
JUnit / MyBatis 报错
    │
    ▼
Termius 是否连着？MySQL 转发是否启用？
    │ 否 → 先建隧道
    ▼
转发列表里是否有「MySQL」而非仅 Redis/phpMyAdmin？
    │ 否 → 增加 MySQL 专用规则
    ▼
本机监听 3306 是否 permission denied / 冲突？
    │ 是 → 换 Local 空闲端口 + 改 yml 端口
    ▼
异常是 Connection refused 还是 Access denied？
    │ refused → 端口/隧道/防火墙
    │ denied → 连错实例或账号密码
    ▼
看 Caused by 最内层 + netstat 验证本机端口
    │
    ▼
测试通过、日志打出 JSON、连接池正常关闭 ✅
```

**核心方法论**：**先保证「物理上能握手」（端口+隧道），再谈「认证与权限」（用户密码）**；**Local port 与 Destination port 分工不同，不要混成一回事**。

---

## 跑持久化集成测试的前置 Checklist

1. Termius **已连接**，且 **MySQL 转发规则为激活状态**。  
2. **Local port** 未被本机其他程序占用；**yml 端口与 Local port 一致**。  
3. **Destination** 指向服务器上 **真实的** MySQL 监听地址与端口。  
4. 数据库已建 **`big_market`**，已导 **`award`** 等表与种子数据。  
5. `spring.profiles.active` 为 **dev**（或测试使用的 profile 能加载到数据源与 `mapper-locations`）。

---

*文档风格对齐：`ClaudeCode/部署排障实录：第三阶段分库分表环境复活记.md`*
