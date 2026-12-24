#!/system/bin/sh
# ===== EasyTier 自恢复 =====
# 只固化「程序」，不固化「你填的组网参数」：
#   /system/etc/easytier 里只有二进制、脚本、网页；
#   网络名称/密码/初始节点/虚拟IP 这些只在 /data/easytier/config.conf，
#   恢复出厂（/data 被清空）或镜像刷到别的盒子时它们不会存在，
#   面板照样起来，等你自己在 9998 里填。
SRC=/system/etc/easytier
DIR=/data/easytier
LOG=$DIR/easytier.log
MK="[bootstrap]"

mkdir -p $DIR/web $DIR/upload $DIR/tmp 2>/dev/null
chmod 755 $DIR 2>/dev/null

put() {   # $1=相对路径  $2=权限
  s=$SRC/$1
  d=$DIR/$1
  [ -f "$s" ] || return 0
  if [ ! -f "$d" ]; then
    cp -f "$s" "$d" && chmod $2 "$d" && echo "$MK $(date +%H:%M:%S) 补装 $1" >> $LOG
    return 0
  fi
  ss=$(stat -c %s "$s" 2>/dev/null)
  ds=$(stat -c %s "$d" 2>/dev/null)
  if [ -n "$ss" ] && [ "$ss" != "$ds" ]; then
    cp -f "$s" "$d" && chmod $2 "$d" && echo "$MK $(date +%H:%M:%S) 更新 $1" >> $LOG
  fi
}

put easytier-core 755
put easytier-cli 755
put etpanel 755
put svc.sh 755
put boot.sh 755
put watchdog.sh 755
put logrotate.sh 755
# 网页：/system 里有几个就补几个，以后加页面不用改这里
for f in $SRC/web/*.html; do
  [ -f "$f" ] || continue
  put "web/$(basename $f)" 644
done

# 只生成「空白」配置，绝不覆盖已有配置，也绝不带任何组网参数
if [ ! -f $DIR/config.conf ]; then
  cat > $DIR/config.conf <<EOF
NETWORK_NAME=
NETWORK_SECRET=
IPV4=
HOSTNAME=
LISTENERS=tcp://0.0.0.0:11010,udp://0.0.0.0:11010,wg://0.0.0.0:11011
MTU=1360
SOCKS5=
DEV_NAME=et0
LOG_LEVEL=info
AUTOSTART=1
LATENCY_FIRST=0
DISABLE_P2P=0
MULTI_THREAD=0
MULTI_THREAD_COUNT=
NO_TUN=0
ENABLE_EXIT_NODE=0
EXIT_NODES=
PROXY_NETWORKS=
EXTRA_ARGS=
PEER=
EOF
  chmod 600 $DIR/config.conf
  echo "$MK $(date +%H:%M:%S) 生成空白配置（无网络名称/密码/节点，待你在面板填写）" >> $LOG
fi

# 设备名自愈：恢复出厂后 settings 会回到默认的 B860AV5.2-M
cur=$(settings get global device_name 2>/dev/null | tr -d '\r')
if [ "$cur" != "CM311-1E" ]; then
  settings put global device_name CM311-1E
  settings put secure device_name CM311-1E
  echo "$MK $(date +%H:%M:%S) device_name 修正为 CM311-1E（原来是 $cur）" >> $LOG
fi

# adb 网络调试端口（persist.* 存在 /data，恢复出厂会丢；写回后下次开机生效）
if [ "$(getprop persist.adb.tcp.port)" != "5555" ]; then
  setprop persist.adb.tcp.port 5555
  echo "$MK $(date +%H:%M:%S) 已写回 adb 网络端口 5555（下次开机 adb 走 5555）" >> $LOG
fi

# 桌面入口壳：当贝桌面只列用户应用（/data/app），priv-app 里的 ETRemote 图标放不上桌面。
# /system 里存一份 ETGate.apk，缺了就装回去 —— 恢复出厂后桌面图标自动回来。
GATE_APK=$SRC/remote/ETGate.apk
if [ -f "$GATE_APK" ] && ! pm path com.cnmeeko.etgate >/dev/null 2>&1; then
  n=0
  while [ $n -lt 6 ]; do
    if pm install -r "$GATE_APK" >/dev/null 2>&1; then
      echo "$MK $(date +%H:%M:%S) ETGate 桌面入口已装回（第 $((n+1)) 次成功）" >> $LOG
      break
    fi
    n=$((n+1)); sleep 3
  done
  [ $n -ge 6 ] && echo "$MK $(date +%H:%M:%S) ETGate 装回失败（已重试 6 次）" >> $LOG
fi

# 重启即清旧日志：历史份（.1/.2）开机直接删，只保留本次开机后的那份
rm -f $DIR/easytier.log.1 $DIR/easytier.log.2 2>/dev/null
rm -f $DIR/access.log.1 2>/dev/null

rm -f $DIR/.manual_stop 2>/dev/null
touch $DIR/.panel_alive 2>/dev/null

echo "$MK $(date +%H:%M:%S) 准备完成，拉起面板/核心/看门狗" >> $LOG
setprop ctl.start etpanel
setprop ctl.start easytier
setprop ctl.start etwatch
