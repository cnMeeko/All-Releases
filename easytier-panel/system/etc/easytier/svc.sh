#!/system/bin/sh
# ===== EasyTier 服务控制 =====
BB=/vendor/xbin/busybox
DIR=/data/easytier
CORE=$DIR/easytier-core
CLI=$DIR/easytier-cli
CFG=$DIR/config.conf
LOG=$DIR/easytier.log
PID=$DIR/easytier.pid

cfg() { $BB grep -m1 "^$1=" $CFG 2>/dev/null | $BB cut -d= -f2-; }

is_running() {
  [ -f $PID ] || return 1
  p=$(cat $PID 2>/dev/null)
  [ -n "$p" ] && [ -d /proc/$p ]
}

do_stop() {
  # 打手动停止标记，看门狗据此不自动复活
  touch $DIR/.manual_stop 2>/dev/null
  if is_running; then
    kill $(cat $PID) 2>/dev/null
  fi
  for d in /proc/[0-9]*; do
    [ -r "$d/cmdline" ] || continue
    c=$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)
    case "$c" in
      *easytier-core*) kill "${d#/proc/}" 2>/dev/null ;;
    esac
  done
  sleep 1
  rm -f $PID
  echo "[$(date +%H:%M:%S)] stopped" >> $LOG
}

do_start() {
  is_running && return 0
  rm -f $DIR/.manual_stop 2>/dev/null
  [ -x "$CORE" ] || { echo "easytier-core 缺失" >> $LOG; return 1; }
  mkdir -p /dev/net 2>/dev/null
  [ -e /dev/net/tun ] || ln -sf /dev/tun /dev/net/tun 2>/dev/null
  chmod 666 /dev/tun 2>/dev/null

  nn=$(cfg NETWORK_NAME)
  [ -z "$nn" ] && { echo "[$(date +%H:%M:%S)] 未配置网络名称，不启动" >> $LOG; return 1; }

  set --
  set -- "$@" --network-name "$nn"

  v=$(cfg NETWORK_SECRET); [ -n "$v" ] && set -- "$@" --network-secret "$v"
  v=$(cfg IPV4);           [ -n "$v" ] && set -- "$@" --ipv4 "$v"
  v=$(cfg HOSTNAME);       [ -n "$v" ] && set -- "$@" --hostname "$v"
  v=$(cfg DEV_NAME);       [ -n "$v" ] && set -- "$@" --dev-name "$v"
  v=$(cfg MTU);            [ -n "$v" ] && set -- "$@" --mtu "$v"
  v=$(cfg SOCKS5);         [ -n "$v" ] && set -- "$@" --socks5 "$v"
  v=$(cfg LOG_LEVEL);      [ -n "$v" ] && set -- "$@" --console-log-level "$v"

  # 监听
  ls=$(cfg LISTENERS)
  if [ "$ls" = "none" ]; then
    set -- "$@" --no-listener
  else
    for one in $(printf '%s' "$ls" | tr ',' ' '); do
      [ -n "$one" ] && set -- "$@" --listeners "$one"
    done
  fi

  # 初始节点（可多个）
  $BB grep "^PEER=" $CFG 2>/dev/null | while IFS= read -r ln; do
    printf '%s\n' "${ln#PEER=}"
  done > /data/local/tmp/et_peers.$$
  while IFS= read -r p; do
    [ -n "$p" ] && set -- "$@" --peers "$p"
  done < /data/local/tmp/et_peers.$$
  rm -f /data/local/tmp/et_peers.$$

  [ "$(cfg LATENCY_FIRST)" = "1" ] && set -- "$@" --latency-first true
  [ "$(cfg DISABLE_P2P)" = "1" ] && set -- "$@" --disable-p2p true
  [ "$(cfg NO_TUN)" = "1" ] && set -- "$@" --no-tun true
  if [ "$(cfg MULTI_THREAD)" = "1" ]; then
    set -- "$@" --multi-thread true
    v=$(cfg MULTI_THREAD_COUNT); [ -n "$v" ] && set -- "$@" --multi-thread-count "$v"
  fi
  if [ "$(cfg ENABLE_EXIT_NODE)" = "1" ]; then
    set -- "$@" --enable-exit-node true
  fi
  v=$(cfg EXIT_NODES); [ -n "$v" ] && set -- "$@" --exit-nodes $v
  v=$(cfg PROXY_NETWORKS); [ -n "$v" ] && set -- "$@" --proxy-networks "$v"

  set -- "$@" --rpc-portal 127.0.0.1:15888

  # 高级附加参数（原样追加）
  extra=$(cfg EXTRA_ARGS)
  echo "[$(date +%H:%M:%S)] starting: $CORE $* $extra" >> $LOG
  # 用 setsid 让核心独立成一个会话，面板被重启/退出时不会把核心一起带走
  $BB setsid $BB nohup $CORE "$@" $extra >> $LOG 2>&1 &
  sleep 2
  # setsid 会 fork，$! 不可靠，按命令行找回真实 pid
  NP=""
  for d in /proc/[0-9]*; do
    [ -r "$d/cmdline" ] || continue
    c=$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)
    case "$c" in
      *easytier-core*) NP="${d#/proc/}" ;;
    esac
  done
  [ -n "$NP" ] && echo "$NP" > $PID
  if is_running; then
    echo "[$(date +%H:%M:%S)] started pid=$(cat $PID)" >> $LOG
  else
    echo "[$(date +%H:%M:%S)] start failed" >> $LOG
    rm -f $PID
    return 1
  fi
}

case "$1" in
  start)   do_start ;;
  stop)    do_stop ;;
  restart) do_stop; sleep 1; do_start ;;
  status)  if is_running; then echo running; else echo stopped; fi ;;
  *)       echo "usage: svc.sh start|stop|restart|status" ;;
esac
