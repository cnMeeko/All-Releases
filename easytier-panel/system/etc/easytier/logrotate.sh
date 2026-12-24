#!/system/bin/sh
# ===== 日志轮转：保留三份（easytier.log / .1 / .2），单份上限 20MB =====
# 关键：不重启核心、不断网。先 cp 备份当前文件，再原地截断，
#       进程持有的文件句柄仍指向同一个 inode，会从 0 继续写。
# 用法：
#   sh logrotate.sh          检查并按需轮转（watchdog 每 30 秒调用）
#   sh logrotate.sh clean    开机清理：删掉 .1/.2 历史份
BB=/vendor/xbin/busybox
DIR=/data/easytier
LOG=$DIR/easytier.log
ACC=$DIR/access.log
MAX=20971520        # 主日志单份上限 20MB
AMAX=5242880        # 访问日志上限 5MB

sz() {
  v=$(stat -c %s "$1" 2>/dev/null)
  [ -n "$v" ] || v=0
  echo "$v"
}

# 开机清理：历史份直接删（重启即清旧日志）
if [ "$1" = "clean" ]; then
  rm -f "$LOG.1" "$LOG.2" 2>/dev/null
  rm -f "$ACC.1" 2>/dev/null
  echo "[$(date +%H:%M:%S)] logrotate: 开机清理历史日志份完成" >> "$LOG"
  exit 0
fi

[ -f "$LOG" ] || exit 0
S=$(sz "$LOG")

# 主日志轮转
if [ "$S" -ge "$MAX" ]; then
  rm -f "$LOG.2" 2>/dev/null
  [ -f "$LOG.1" ] && mv -f "$LOG.1" "$LOG.2" 2>/dev/null
  cp -f "$LOG" "$LOG.1" 2>/dev/null
  : > "$LOG"
  echo "[$(date +%H:%M:%S)] logrotate: 主日志 $S 字节 -> easytier.log.1（保留 3 份）" >> "$LOG"
fi

# 访问日志：只保留一份，超限直接清空
if [ -f "$ACC" ]; then
  A=$(sz "$ACC")
  if [ "$A" -ge "$AMAX" ]; then
    : > "$ACC"
  fi
fi

exit 0
