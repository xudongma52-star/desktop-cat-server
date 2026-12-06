# 猫的角落：公开代码备份

公开仓库为 [xudongma52-star/desktop-cat-server](https://github.com/xudongma52-star/desktop-cat-server)。默认开发分支是 main。代码备份放在单独的、带日期的 backup/public-code-YYYYMMDD 分支。每次使用新的分支名，不强制覆盖已发布的备份。

## 如何读取备份

备份分支的 releases/ 保存各版本实际匹配到的源文件，backups/ 保存历史发布归档中实际匹配到的源文件。snapshot.json 逐版本记录匹配数量、已知路径但内容未匹配的数量和原本使用 CRLF 的文件。备份内容使用清单指定的 Git 对象。需要精确恢复服务器文本时，从 Git 对象读取字节，对 originalCRLF 中的路径将 LF 转回 CRLF。

这些目录是源文件快照。同一个文件出现在多个版本时，Git 共用其内容对象。对现有发布仅保留可匹配的源码；历史归档中的源码来自 2026-10-13 发布前保存的上一版代码。批准清单之外的路径不纳入 unmatchedKnownPaths 计数。数据库、上传文件、容器快照及配置值均不属于此备份。仅有匹配数量不能证明整套线上应用可从快照独立重建。

可在独立目录运行 `git clone --single-branch --branch backup/public-code-20261204 https://github.com/xudongma52-star/desktop-cat-server.git code-backup-review` 查看首批快照。备份所用脚本、一次性服务配置和这份约定随快照保存在 tools/code-backup/，也保存在开发工作区的 deploy/code-backup/。

## AI 执行约定

1. 从本地仓库根运行 `node deploy/code-backup/build-catalog.cjs <本地工作目录>`，仅以 GitHub 上 main、dev 可达的已公开路径和内容为默认清单。首次公开的新代码需先核对内容是否含凭据或用户资料，再把已审查的路径和 SHA-256 作为工作目录之后的 JSON 文件参数传入。每项格式为 {"path":"apps/...","sha256":"..."}。同一路径有多个已审查版本时，把对应的本地源码放在工作目录的 reviewed/<sha256>，清单可包含多项。
2. 将 public-catalog.json 安装到服务器 /opt/desktop-cat/app/code-backup/。执行 `systemctl start desktop-cat-code-receipt.service` 并确认成功后，从 /run/desktop-cat-code-receipt.json 读取结果到本地工作目录的 receipt.json。服务只输出批准的路径、内容标识及汇总数量。原始文件、数据库、上传、配置值、容器环境、日志、私钥和整个备份包均留在服务器。
3. 本地执行 `node deploy/code-backup/create-snapshot.cjs <本地工作目录>`，得到独立的快照提交。检查清单及提交树后，使用本机 Git 身份推送该提交到目标仓库的新备份分支，再用 git ls-remote 验证提交。不要对本地工作区或服务器执行 git add -A，不要把 GitHub 写入凭据部署到生产服务器。
4. 服务器入口由 systemd 一次性启动，无公网、无数据库连接，项目目录只读。服务不做删除、迁移、定期上传或回收。业务数据继续按原项目方式保存和恢复。
