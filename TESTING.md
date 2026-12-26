# 后端测试

在快照根目录使用 JDK 21 和 Maven 3.9。首次运行需要 Maven 依赖仓库可用。

| 范围 | 命令 | 用例数 |
| --- | --- | --- |
| 默认单元测试 | `mvn clean test` | 68 个执行，14 个容器用例跳过 |
| 全量测试 | `mvn "-Dzhida.integration=true" clean test` | 82 个执行 |

全量测试需要能运行 Linux 容器的 Docker 引擎，并能取得 Testcontainers 清理镜像、`redis:7.4.2-alpine` 和 `mysql:8.0.40`。结果位于 `target/surefire-reports/`。

集成测试自行创建一次性容器，使用动态映射端口。Flyway 每个用例独占临时数据库。Redis 限流和会话测试为每个方法分配唯一键前缀，结束时按实际访问的键清理。Spring Boot 注册与评估流程使用独立容器和专用测试配置，模型、知识库和 OSS 使用替身。无需提供业务连接地址或凭据。
