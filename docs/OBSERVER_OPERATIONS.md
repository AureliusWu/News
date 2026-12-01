# 独立新闻观察器操作

在 Actions 中选择 Independent News Freshness Observer，使用 Run workflow：

- `continuous=false`（默认）：一次取样，适合人工检查；所有 schedule 运行也始终单次取样。
- `continuous=true`：仅本次手动运行执行 11 次取样，目标间隔 30 分钟，约覆盖五小时；不是新建定时任务。
- `expected_version` 与 `expected_revision`：保持与实际受评应用绑定，revision 必须为完整源码 SHA。留空时使用既有 pinned repository variables/工作流默认值，不得用新版本参数承认旧样本。

旧 repository variable `NEWS_OBSERVER_CONTINUOUS` 不再激活连续模式；无需为了开启/关闭连续观察而修改它。脚本仍读取同名环境变量，但该值由 workflow 的事件类型和 continuous 输入派生，schedule 固定 false。

观察器不会因连续取样自动开启恢复。`NEWS_AUTO_RECOVERY_ENABLED`、`NEWS_RECOVERY_REF` 仍为独立控制，原固定标签核验、单次上限与发布冲突检查保持。历史 Artifact 恢复失败不能以空历史替代；真实取样、数据绑定、七天覆盖率和任务是否成功分别判断。绿色任务不代表七天门禁通过，也不代表所有新闻源健康。

每个运行的 Actions 摘要显示当次最新直接样本。FRESH 表示已绑定应用的本次快照满足两小时目标，STALE 表示有效快照超过时限。摘要和七天门禁都用观察及生成时间复算年龄。取样或响应不完整显示 UNAVAILABLE，版本或源码绑定不符显示 UNBOUND，时间、采集门禁、同代报告或原始工件异常显示 INVALID。除 FRESH 以外各状态会生成一条 Actions 工作流警告，原始样本及七天报告继续留在工件中。工作流警告是 Actions 注解，不能独立发送邮件或 GitHub Inbox 通知。

调度摘要独立显示距最近记录的定时 Pages 运行的时长，以及取样窗口内已见的最大相邻间隔。查询仅限过去七天 main 的 schedule 事件，最多 400 条，足以涵盖正常的 336 次半小时触发。达到上限会注明记录可能不全。公开页面或来源报告请求失败时仍查询调度历史，并保留已读取的快照年龄。调度指标只能说明已记录触发的间隔，不能验证平台调度原因。

每个公开资源最多读取 8 MiB 解压后的响应正文。达到上限后中止读取并记为请求失败，已读取的其他观测字段仍保留。
