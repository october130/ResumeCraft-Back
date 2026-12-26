# 职达 Agent · 简历评测与模拟面试

职达 Agent 帮求职者把简历中的项目经历变成可以练习的面试题。上传简历后，先找出描述不清的地方，再选择岗位方向进行模拟面试。答完后，可以逐题对照自己的回答、点评和参考答案，决定下一轮该练什么。

本仓库提供 Spring Boot 后端。页面来自 [ResumeCraft-Front](https://github.com/october130/ResumeCraft-Front)。下图为本地登录后的实际界面，使用虚构账号、示例简历和预置的评分、题目与回答，分数仅用于说明操作流程。

[简历评测](#简历评测) · [模拟面试](#模拟面试) · [面试助手与知识库](#面试助手与知识库) · [数据与账号](#数据与账号) · [模型管理](#模型管理) · [本地运行](#本地运行)

## 从工作台开始

第一次使用可以直接选「上传简历」。想先练习通用题，也可以从「创建面试」进入，无需先上传文件。

![工作台的简历和面试概览、快捷入口及最近记录](docs/screenshots/dashboard.png)

<details>
<summary>注册与登录</summary>

注册时填写用户名、手机号、密码和验证码，邮箱选填。已有账号可用手机号和密码登录。如果系统提示新设备验证，按页面提示完成验证。

![注册表单](docs/screenshots/register.png)
![手机号与密码登录](docs/screenshots/login.png)

</details>

## 简历评测

### 上传与跟踪

将 PDF 或 DOCX 文件拖入上传区，单份不超过 10 MB。上传记录会显示处理状态，完成后从列表打开对应文件的报告。

![上传简历与处理记录](docs/screenshots/resume-upload.png)

### 读懂评分

报告按内容、结构、技能匹配、表达和项目五个维度展示得分。先看总结，再把具体建议对应到简历原文。报告支持导出 PDF。

例如，示例简历提到了用 Redis 限制重复提交。修改时可以补充哪些请求会重复、数据库怎样兜底，以及实际压测中观察到的变化。没有测量过的数据应留待验证。

![简历报告中的总分、五维雷达图和优势](docs/screenshots/resume-detail.png)

<details>
<summary>简历列表与评分总览</summary>

用文件名和上传时间区分不同版本。评分总览适合快速比较总分，分项未显示时，打开对应报告查看。

![简历列表与最新评分](docs/screenshots/resume-list.png)
![已评分简历汇总](docs/screenshots/resume-scores.png)

</details>

## 模拟面试

### 选择方向与难度

选择 Java 后端、前端开发、Python、Go 开发或数据结构与算法，设置初级、中级或高级难度，每场可选 3 至 10 题。想练习简历中的项目时，在页面底部关联简历。

![创建面试时选择岗位、难度、题数和简历](docs/screenshots/interview-create.png)

### 逐题作答

以「预约接口怎样避免用户重复提交？」为例，可以先描述两次请求同时到达的情况，再解释 Redis 拦截和数据库唯一索引各自的作用。写完按 **Ctrl + Enter** 或点击提交按钮进入下一题。

![面试题目、作答进度与输入区](docs/screenshots/interview-session.png)

### 对照报告复盘

最后一题提交后，后台异步评估。报告生成后，先看总体评价，再逐题对照原回答、评分、反馈和参考答案。示例中第一题的反馈指出，回答还可以补充请求失败后的重试策略。

![面试报告的总体评价与逐题反馈](docs/screenshots/interview-report.png)

<details>
<summary>继续答题与查找历史报告</summary>

面试记录同时显示作答进度和评估状态。继续答题依赖创建面试时保存在浏览器中的题目，请使用原浏览器并保留站点数据。只想回看已完成的场次时，进入「评估报告」。

![面试记录中的进行中和已完成场次](docs/screenshots/interview-list.png)
![按方向和时间查找评估报告](docs/screenshots/interview-reports.png)

</details>

## 面试助手与知识库

**AI 面试助手**适合围绕一道题追问。把自己的方案写进问题里，例如「预约接口用了 Redis 和唯一索引，面试时怎样解释两者各自解决的问题？」页面提示回答仅保留在当前会话中。

![面试助手的常用提问与示例输入](docs/screenshots/ai-helper.png)

**知识库**按方向整理岗位说明和面试题库。选择方向和资料类型后点击「查找」，可以在练习前了解岗位关注点。

![知识库资料分类和查找入口](docs/screenshots/knowledge.png)

## 数据与账号

「数据分析」展示面试状态、简历评分分布和各技能方向的练习次数。当前版本的已完成评估计数可能与报告列表不一致，查找具体报告请以「评估报告」列表为准。

![数据分析中的分布图与技能方向统计](docs/screenshots/analytics.png)

<details>
<summary>个人中心与账号安全</summary>

个人中心汇总账号资料和使用数据。账号安全页可查看手机号和邮箱绑定状态、密码设置状态及登录记录入口。

![个人中心的账号与使用概览](docs/screenshots/profile.png)
![账号安全与登录记录入口](docs/screenshots/account-security.png)

</details>

## 模型管理

管理员可在「系统管理 → AI 模型配置」维护兼容 OpenAI 接口的服务商、模型和启用状态。服务商密钥在列表中脱敏显示。接入后应分别验证对话和知识库检索，资料清单可见并不代表向量检索已经可用。

![管理员配置服务商与模型](docs/screenshots/admin-ai-models.png)

## 本地运行

1. 准备 JDK 21、Maven 3.9、MySQL 8 和 Redis。为本项目创建独立空库，默认库名为 `resume_analyzer`，默认 Redis 数据库为 3。
2. 参考 [应用配置](src/main/resources/application.yml) 设置数据库连接、`DB_PASSWORD`、`JWT_SECRET` 和 `AI_ENCRYPTION_KEY`。按需配置 `DASHSCOPE_API_KEY`、对象存储和 Nacos。通过环境变量或配置中心注入实际凭据。
3. 在仓库根目录运行 `mvn spring-boot:run`。后端默认监听 8081，Flyway 启动时执行[数据库迁移](src/main/resources/db/migration)。已有业务库请先备份并核对版本，默认关闭自动基线。
4. 在独立前端仓库运行 `npm ci` 和 `npm run dev`，访问 [本地登录页](http://localhost:5173/#/login)。开发代理将 `/api` 请求转发至后端。

### 接口与测试

| 入口 | 用途 |
| --- | --- |
| `POST /api/ai-helper/chat` | 当前前端面试助手使用的问答接口 |
| `POST /api/agent/chat` | Agent 对话，可调用简历、面试记录和职业知识检索工具 |
| `POST /api/agent/chat/stream` | 通过 SSE 接收流式回复 |
| `DELETE /api/agent/chat/{conversationId}` | 清理指定对话的历史记录 |

运行 `mvn test` 执行默认测试。包含 MySQL 和 Redis 容器的集成测试需要可用的 Docker 环境，详见[测试说明](TESTING.md)。
