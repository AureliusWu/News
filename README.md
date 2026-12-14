# Global News

<!-- project-badges:start -->
[![Version](https://img.shields.io/github/v/tag/AureliusWu/News?sort=semver&style=flat-square&label=version)](https://github.com/AureliusWu/News/tags) [![Build](https://github.com/AureliusWu/News/actions/workflows/deploy-gh-pages.yml/badge.svg?branch=main)](https://github.com/AureliusWu/News/actions/workflows/deploy-gh-pages.yml) [![Last commit](https://img.shields.io/github/last-commit/AureliusWu/News?style=flat-square)](https://github.com/AureliusWu/News/commits/main) [![License](https://img.shields.io/github/license/AureliusWu/News?style=flat-square)](LICENSE)
<!-- project-badges:end -->

当前网页正式版：`1.2.0`，状态为 `RELEASED_WITH_WARNINGS`。

移动端优先的全球新闻聚合 PWA。公开版本使用 GitHub Actions 定时生成新闻快照并部署到 GitHub Pages，不依赖常驻公网 API。

[访问网站](https://aureliuswu.github.io/News/) · [网页 Release](https://github.com/AureliusWu/News/releases/tag/v1.2.0) · [Android 正式 APK](https://github.com/AureliusWu/News/releases/tag/android-v0.1.0)

## 核心能力

- 地区、来源和关键词筛选。
- 事件聚合、事件详情与报道时间线。
- 事件关注、收藏、筛选方案与本地备份。
- GitHub Actions 定时生成和发布静态新闻快照。
- 独立 freshness observer 监测线上数据新鲜度；计划任务单次取样，手动 continuous=true 才启用连续取样，详见 [观察器运行说明](docs/OBSERVER_OPERATIONS.md)。工作流成功不等于数据新鲜。
- PWA 安装与 GitHub Pages 部署。

## 本地开发

前端使用 Node.js 22。从仓库根目录开始，使用已提交的 npm 锁文件：

```bash
cd frontend
npm ci
npm run typecheck
npm test
npm run dev
```

可选后端与快照采集器都使用 Python 3.12，推荐使用两个独立虚拟环境（它们的依赖版本不同）。以下命令各自从仓库根目录开始：

```bash
# 后端环境
python -m pip install -r backend/requirements.lock
cd backend
python -m pytest -q
```

```bash
# 快照环境
python -m pip install -r scripts/snapshot/requirements.lock
python -m unittest discover -s scripts/snapshot -p 'test*.py'
```

修改直接依赖后，在仓库根目录更新对应锁文件并重跑测试：

```bash
uv pip compile --universal --python-version 3.12 backend/requirements.txt -o backend/requirements.lock
uv pip compile --universal --python-version 3.12 scripts/snapshot/requirements.txt -o scripts/snapshot/requirements.lock
```

[`.env.example`](.env.example) 是本机可选后端 / 历史 Docker 路径的配置模板，不是访问公开 Pages 所需条件。本地验证、WSL 原生安装与 Docker 构建使用提交的锁文件。Pages 的主线快照采集也使用锁文件。显式选择早于锁文件的应用版本构建时，Pages 使用该版本的直接依赖清单。

前端通过 Vite 读取 `frontend/.env.local`。常规前端门禁见 [前端 CI](.github/workflows/ci.yml)，Python 锁和观察器由 [观察器 CI](.github/workflows/observer-ci.yml) 校验。修改容器构建输入时，[Docker CI](.github/workflows/docker-ci.yml) 会在 PR 中构建后端和前端镜像，并使用模拟来源验证采集、数据库与代理 API。

## AI / 维护者入口

修改前先读 [AGENTS.md](AGENTS.md)。当前发行事实、风险接受与未完成验收见 [v1.2.0 发布交接](docs/V1.2.0_HANDOFF.md) 和 [v1.2.0 风险记录](docs/V1.2.0_RELEASE_WAIVERS.md)。

- 不借用旧版本豁免或验收结果给新版本放行。
- 新闻源配置化，不把来源硬编码进业务逻辑。
- 数据库变更通过 Alembic 管理。
- 当前公开形态以静态快照为主；历史 Docker / PostgreSQL 路径仍保留在代码和文档中。
- 历史发布、逐轮验收和旧版本证据继续留在 `docs/` 与 Release，不回填进 README。

## License

MIT License。