#!/system/bin/sh
# 银城：切换“默认隐藏悬浮窗”
# /data/data 在 root 命名空间下不可见，这里用外置目录（游戏自己的外部 files 目录）
F=/storage/emulated/0/Android/data/com.happyelements.silverpalace/files/spc_ui_hidden
if [ -f "$F" ]; then
  rm -f "$F"
  echo "悬浮窗：恢复显示（重进游戏生效）"
else
  mkdir -p /storage/emulated/0/Android/data/com.happyelements.silverpalace/files 2>/dev/null
  touch "$F"
  chmod 644 "$F" 2>/dev/null
  echo "悬浮窗：已隐藏（重进游戏生效）"
fi
