# 逐风记账

一款离线使用的 Android 个人账本。可以从微信、支付宝的付款通知和支付成功页记账，也可以一次选多张账单截图，核对后一键导入。

> 逐风记账基于 [FridayKoi/WhereIsMyMoney](https://github.com/FridayKoi/WhereIsMyMoney) 修改，感谢 Friday 开源原项目！

本项目仅供个人使用，维护者不将其用于任何商业用途。源码沿用 [Apache License 2.0](LICENSE)。

[下载 Android 安装包](https://github.com/CREAYBOYLOVE/Zhufeng-Ledger/releases/latest) · [使用指南](docs/使用指南.md) · [版本记录](CHANGELOG.md)

## 日常使用

| 想做什么 | 怎么操作 |
| --- | --- |
| 付款后自动记账 | 在「设置」开启通知使用权和无障碍服务，确认两项都显示已连接。Android 14 起可分别开启微信扫码和支付宝的本机图像识别，支持支付宝碰一下结果页，不保存图片。 |
| 批量补记 | 在「明细」点「识别账单」，选微信或支付宝的账单列表截图。应用会筛掉疑似重复项，核对后点「记入」。 |
| 查看收支 | 在「图表」切换月视图或年视图，查看分类和趋势。红色代表支出，蓝色代表收入。 |
| 修改记录 | 点开一笔明细，可更正金额、商家或分类。需要手动补记时点「记一笔」。 |
| 迁移账本 | 在「设置」导入小乖记账的七列 XLSX，或导出全部账单为 CSV。当前版本不能直接导回 CSV。 |

**想移除最近任务卡片并继续记账**，请开启「常驻后台」，再点「收起到后台」。下拉通知栏可以检查两路监听的连接状态。直接上划卡片时，部分手机会结束进程，恢复时间由系统决定。

## 安装与隐私

- 支持 Android 10 及以上版本。包名为 `cn.qingzhang.local`。已安装同签名的青禾记账 1.0 或逐风记账旧版时，可直接覆盖安装。卸载或清除数据会删除本地账本。
- 无需登录，应用没有联网权限。账本保存在本机，截图由内置的 ML Kit 中文识别模型处理。导出的 CSV 是明文，请妥善保管。
- 自动记账需要范围较广的系统授权。应用仅针对微信、支付宝识别支付信息，不代为操作付款。可随时在系统中撤销通知使用权和无障碍授权。只使用手动记账或截图导入时可以跳过这两项授权。
- 隐藏通知、页面变化或系统清理可能造成漏记。相近的两笔交易可能被合并。请以支付平台账单为准，详见[识别与去重说明](docs/使用指南.md)。

## 从源码构建

准备 JDK 17 和 Android SDK 36，设置 `JAVA_HOME` 和 `ANDROID_HOME`，在项目根目录运行以下命令。

```powershell
# Windows
.\gradlew.bat testReleaseUnitTest assembleRelease
```

```sh
# macOS 或 Linux
./gradlew testReleaseUnitTest assembleRelease
```

Gradle Wrapper 使用 8.13。生成的未签名 APK 位于 `app/build/outputs/apk/release/`。自行构建时请使用自己的签名密钥，签名不同的安装包无法覆盖更新。

## 改动与署名

原项目的交易模型、SQLite 读写和两路支付识别基于[这个上游版本](https://github.com/FridayKoi/WhereIsMyMoney/tree/e29ae0315fd66605057cd86c29466bd0b048b8e0)改编。逐风使用独立包名和数据库，以整数分存储金额，重做了明细与图表，新增截图识别、导入导出、跨渠道查重和后台状态提示。版权及改动说明见 [NOTICE](NOTICE)。
