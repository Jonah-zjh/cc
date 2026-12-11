# Read You 课程实践维护仓库

## 基线

- 上游项目：https://github.com/ReadYouApp/ReadYou
- 基线版本：0.16.2
- 基提交：`091c9207527a10a135b307c9f7747306da36f686`
- 维护分支：`codex/local-backup`

## 维护功能

新增“离线账户备份与恢复”：

- 导出当前本地账户的分组、订阅源和非默认文章状态；
- 使用 `kotlinx.serialization` 生成带版本号的 JSON；
- 对备份负载计算 SHA-256，导入前校验格式版本和完整性；
- 恢复时按分组名复用分组、按订阅源 URL 复用订阅源；
- 按订阅源 URL + 文章链接匹配文章，并恢复已读、收藏和稍后读状态；
- 可选择同时恢复应用偏好；
- 不导出密码、Cookie、加密密钥和文章正文。

## 主要新增/修改文件

- `app/src/main/java/me/ash/reader/domain/model/backup/BackupModels.kt`
- `app/src/main/java/me/ash/reader/domain/service/BackupCodec.kt`
- `app/src/main/java/me/ash/reader/domain/service/BackupService.kt`
- `app/src/main/java/me/ash/reader/ui/page/settings/backup/BackupPage.kt`
- `app/src/main/java/me/ash/reader/ui/page/settings/backup/BackupViewModel.kt`
- `app/src/main/java/me/ash/reader/domain/repository/ArticleDao.kt`
- `app/src/main/java/me/ash/reader/ui/page/nav3/AppEntry.kt`
- `app/src/main/java/me/ash/reader/ui/page/settings/SettingsPage.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values-zh-rCN/strings.xml`
- `app/src/test/java/me/ash/reader/domain/service/BackupCodecTest.kt`

## 验证

```shell
./gradlew :app:compileFdroidDebugKotlin
./gradlew :app:testFdroidDebugUnitTest --tests "me.ash.reader.domain.service.BackupCodecTest"
./gradlew :app:assembleFdroidDebug
```

验证结果：

- Kotlin 编译成功；
- `BackupCodecTest` 3 个测试全部通过；
- F-Droid Debug APK 打包成功；
- `git diff --check` 通过。

## 说明

课程报告、代码标注 CSV、精读清单、维护补丁和 APK 作为独立附件提交。本仓库保留完整 Git 提交历史，便于教师检查维护代码及构建过程。