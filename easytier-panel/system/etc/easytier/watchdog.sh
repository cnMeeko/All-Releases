#!/system/bin/sh
# ===== 看门狗：面板心跳丢失→重启面板；核心掉线（非手动停止）→自动拉起；日志超限→轮转 =====
# 说明：不用网络探测。面板假死时端口仍可 TCP 连接，wget 会一直挂在读上，
#      所以改为让面板每 10 秒刷新 /data/easytier/.panel_alive，这里只看文件时间。
BB=/vendor/xbin/busybox
DIR=/data/easytier
LOG=$DIR/easytier.log
HB=$DIR/.panel_alive

while true; do
  $BB sleep 30

  # 1) 面板健康：心跳超过 90 秒没更新就强杀重启
  if [ -f "$HB" ]; then
    # 注意：busybox 的 stat -c %Y 在这台盒子上返回空，必须用系统自带的 stat（toybox）
    t=$(stat -c %Y "$HB" 2>/dev/null)
    [ -n "$t" ] || t=$($BB stat -c %Y "$HB" 2>/dev/null)
    now=$(date +%s)
    if [ -n "$t" ]; then
      age=$((now - t))
      if [ "$age" -gt 90 ]; then
        echo "[$(date +%H:%M:%S)] watchdog: 面板心跳 ${age}s 未更新，重启 etpanel" >> $LOG
        P=$(pidof etpanel)
        [ -n "$P" ] && kill -9 $P 2>/dev/null
        $BB sleep 2
        setprop ctl.start etpanel 2>/dev/null
        rm -f "$HB"
      fi
    fi
  fi

  # 2) 核心守护：配置了网络名称、且不是手动停止的，进程不在就拉起
  nn=$($BB grep -m1 '^NETWORK_NAME=' $DIR/config.conf 2>/dev/null | $BB cut -d= -f2-)
  # 正在切换组网（.rebind_lock）时不要插手，否则会和面板抢着启停核心
  if [ -n "$nn" ] && [ ! -f $DIR/.manual_stop ] && [ ! -f $DIR/.rebind_lock ]; then
    if [ "$(sh $DIR/svc.sh status 2>/dev/null)" != "running" ]; then
      echo "[$(date +%H:%M:%S)] watchdog: 核心未运行，自动拉起" >> $LOG
      sh $DIR/svc.sh start
    fi
  fi

  # 3) 日志轮转：主日志 20MB 滚动，保留三份；访问日志 5MB
  sh $DIR/logrotate.sh 2>/dev/null
done
