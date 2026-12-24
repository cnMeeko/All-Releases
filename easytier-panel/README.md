# EasyTier 机顶盒网页面板（CM311-1E 固化方案）

Android TV 盒子（CM311-1E / S905L3S / Android 9 / root）上的自建 EasyTier 管理面板：**9998 网页面板 + EasyTier 核心 + 看门狗**，全部由 Android `init` 拉起，程序固化在系统分区，恢复出厂或刷到别的盒子都不丢。

> 本目录只放**源码与脚本**，不含线刷镜像和 APK 发布包；APK 产物见本仓库的 Releases。

## 架构

```
/system/etc/init/easytier.rc          开机编排（sys.boot_completed → etbootstrap）
   ├─ etbootstrap  /system/etc/easytier/bootstrap.sh   把程序铺回 /data/easytier，修设备名/adb端口，装桌面入口
   ├─ etpanel      /data/easytier/etpanel -port 9998 -dir /data/easytier   root，独立进程
   ├─ easytier     /data/easytier/boot.sh              准备 TUN 并按配置拉起核心
   └─ etwatch      /data/easytier/watchdog.sh          看门狗：面板假死重启面板、核心掉线拉起、日志轮转
```

关键点：**后端不是 APP**。`etpanel` 是 init 直接 fork 的原生 Go 进程（PPID=1、uid=0），监听 `:::9998`；`easytier-core` 同理。APK（`com.cnmeeko.etremote`）只是一个 WebView 外壳，没有任何 Service，卸载它不影响面板与组网。

## 目录

```
bin/etpanel                          Go 后端二进制（v 内嵌网页由 web/ 提供）
system/etc/easytier/
  boot.sh                            开机准备 TUN + 按配置启核心
  svc.sh                             核心启停/重启/状态（读取 config.conf）
  bootstrap.sh                       /data 自恢复：补装/更新程序，生成空白配置，清历史日志，拉起三个服务
  watchdog.sh                        面板心跳 + 核心守护 + 日志轮转（每 30s）
  logrotate.sh                       日志轮转：单份 20MB，保留 3 份；clean 用于开机清理
  web/*.html                         面板页面（index/login/config/settings/password/help/about）
  remote/ETGate.apk                  桌面入口壳（当贝桌面只列用户应用，用它把图标放上桌面）
system/etc/init/easytier.rc          init 服务定义
apps/etgate/                         桌面入口壳 Android 工程（Java）
apps/etremote/                       「远程管理」盒内入口 Android 工程（Java，WebView 打开 9998）
```

## 个人参数绝不固化

`/system/etc/easytier` 里只有程序与空白模板；网络名称、网络密码、初始节点、虚拟 IP 等只存在于 `/data/easytier/config.conf`（600）。恢复出厂（`/data` 被清）或镜像刷到别的盒子时这些参数不存在，面板照样起来，等用户在 9998 里填。

## 日志

`/data/easytier/easytier.log`（核心 stdout/stderr + 脚本日志）增长很快，已加轮转：

- `logrotate.sh` 每 30 秒由看门狗检查一次，超过 **20MB** 就：`rm .2` → `.1` 改名 `.2` → `cp` 当前为 `.1` → 原地截断当前文件
- 用 **cp + 截断**而不是 mv，是为了不动进程持有的 fd：**轮转不重启核心、不断网**
- 开机时（`bootstrap.sh` 末尾）直接删掉 `.1/.2`，即历史份在重启时清掉
- `access.log` 超过 5MB 直接清空

## 部署到另一台 root 盒子

```sh
adb push system/etc/easytier /system/etc/easytier   # 先 mount -o rw,remount /system
adb push system/etc/init/easytier.rc /system/etc/init/easytier.rc
adb shell "chmod 755 /system/etc/easytier/*.sh /system/etc/easytier/etpanel"
adb shell "mount -o ro,remount /system"
adb shell "setprop ctl.start etbootstrap"           # 或直接重启
```

`bootstrap.sh` 会把 `/system/etc/easytier` 与 `/data/easytier` 按文件大小比对，缺了就补、版本变了就更新，因此后续迭代只要替换系统分区里的文件即可。

## 关于 EasyTier 核心

`easytier-core` / `easytier-cli` 来自上游 EasyTier 官方 release（未随本目录分发），部署时放入 `/system/etc/easytier/` 即可。

## 已知限制

- `bin/etpanel` 只有编译产物，Go 源码未随本仓库发布；要改接口/页面逻辑需重新编译后替换。
- 面板默认密码 `admin`；局域网访问要密码，本机 `127.0.0.1` 免密（供盒内 APK 使用）。
