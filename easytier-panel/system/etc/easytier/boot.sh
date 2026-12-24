#!/system/bin/sh
# ===== 开机：准备 TUN，并强制拉起 EasyTier（面板由 init 单独守护）=====
# 自启为强制行为，与任何界面开关无关：只要配置里有网络名称就启动。
BB=/vendor/xbin/busybox
DIR=/data/easytier

mkdir -p /dev/net 2>/dev/null
[ -e /dev/net/tun ] || ln -sf /dev/tun /dev/net/tun 2>/dev/null
chmod 666 /dev/tun 2>/dev/null

# 等配置文件就绪（/data 挂载与 init 时序）
i=0
while [ $i -lt 20 ]; do
  [ -s $DIR/config.conf ] && break
  $BB sleep 1
  i=$((i+1))
done

# 有网络名称才启动，避免空配置时反复重连报错
nn=$($BB grep -m1 '^NETWORK_NAME=' $DIR/config.conf 2>/dev/null | $BB cut -d= -f2-)
if [ -n "$nn" ]; then
  sh $DIR/svc.sh start
fi

exit 0
