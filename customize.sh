VER=$(grep "^version=" "$MODPATH/module.prop" 2>/dev/null | cut -d= -f2)
[ -z "$VER" ] && VER="v1.0.3"
ui_print "- 正在安装 银城 ${VER}（Zygisk 画质模块）"
ui_print "- 目标：com.happyelements.silverpalace（国服）"
ui_print "- 请勿与其他悬浮窗模块同时启用，避免悬浮窗重叠"
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/zygisk/arm64-v8a.so" 0 0 0755
set_perm "$MODPATH/classes.dex" 0 0 0644
set_perm "$MODPATH/roleplus.lua" 0 0 0644
