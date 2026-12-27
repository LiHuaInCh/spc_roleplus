// ============================================================
// 银宫 · 角色画质 (Silver Palace Role Plus)
// 原创 Zygisk 模块：角色画质专精 + 长按悬浮窗隐藏
// 目标：com.happyelements.silverpalace (国服, libUnreal build c37d434c)
// ============================================================
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <dlfcn.h>
#include <link.h>
#include <pthread.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <time.h>
#include <android/log.h>

#include "zygisk.hpp"

#define TAG "SpcRole"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

#ifndef RTLD_NOLOAD
#define RTLD_NOLOAD 4
#endif

static const char *PKG = "com.happyelements.silverpalace";
static const char *MOD_DIR = "/data/adb/modules/spc_roleplus";
static const char *DEX_PATH = "/data/adb/modules/spc_roleplus/classes.dex";
static const char *STATUS_FILE = "/data/data/com.happyelements.silverpalace/files/spc_status.txt";

// 国服 libUnreal.so (build c37d434c41d0655ad347f64078d49b3bda4bf356) 固定 RVA
static const uint64_t RVA_LUA_LOADBUFFERX = 0xd04ba3cULL; // luaL_loadbufferx
static const uint64_t RVA_LUA_PCALLK = 0xd048460ULL;      // lua_pcallk

// 这段 Lua 会被注入到游戏的 Lua 状态里：读角色向配置 -> SetCVar_CPP 应用 -> 周期校验
static const char LUA_SCRIPT[] = R"LUA(
local boot_ok = pcall(function()
  if _G.__spc_role_installed then return end
  if not (_SP and _SP.DynamicScaleSystem) then return end
  if not (UE and UE.USPFunctionLibrary and UE.USPFunctionLibrary.SetCVar_CPP) then return end

  local LUA_VER = "v6"
  local BASE = "/data/data/com.happyelements.silverpalace/files/"
  local CFG = BASE .. "spc_profile.cfg"
  local STATUS = BASE .. "spc_status.txt"

  local setcv = UE.USPFunctionLibrary.SetCVar_CPP
  local getcv = nil
  if UE.UKismetSystemLibrary and UE.UKismetSystemLibrary.GetConsoleVariableFloatValue then
    getcv = UE.UKismetSystemLibrary.GetConsoleVariableFloatValue
  end

  local sunMode = 0
  local npcLvl = 0
  local last_txt = nil
  local items = {}
  local prev = {}
  local total = 0
  local good = 0
  local verify_i = 0

  local function near(a, b)
    if a == nil or b == nil then return false end
    local d = a - b
    if d < 0 then d = -d end
    local lim = b * 0.002
    if lim < 0.02 then lim = 0.02 end
    return d <= lim
  end

  local function read_cv(k)
    local cur = nil
    if getcv then
      pcall(function() cur = UE.UKismetSystemLibrary.GetConsoleVariableFloatValue(k) end)
    end
    if type(cur) == "number" then return cur end
    return nil
  end

  local function parse(txt)
    items = {}
    sunMode = 0
    npcLvl = 0
    for line in txt:gmatch("[^\r\n]+") do
      local k, v = line:match("^%s*([^=%s]+)%s*=%s*([^%s]+)%s*$")
      if k then
        if k == "sun_csm" then
          sunMode = tonumber(v) or 0
        elseif k == "npc_lvl" then
          npcLvl = tonumber(v) or 0
        else
          items[#items + 1] = { k, v }
        end
      end
    end
    total = #items
  end

  local function apply_changes()
    for i = 1, total do
      local k = items[i][1]
      local v = items[i][2]
      if prev[k] ~= v then
        pcall(function() setcv(k .. " " .. v) end)
        prev[k] = v
      end
    end
  end

  local function count_good()
    local g = 0
    for i = 1, total do
      local v = items[i][2]
      local exp = tonumber(v)
      if exp then
        local cur = read_cv(items[i][1])
        if cur and near(cur, exp) then g = g + 1 end
      else
        g = g + 1
      end
    end
    return g
  end

  -- ===== 太阳级联阴影（Lua 对象级） =====
  local function find_world()
    local ok, w
    if _G and type(_G.GetCurrentWorld) == "function" then
      ok, w = pcall(_G.GetCurrentWorld)
      if ok and w then return w end
    end
    if _SP and type(_SP.GetCurrentWorld) == "function" then
      ok, w = pcall(_SP.GetCurrentWorld)
      if ok and w then return w end
    end
    if UE and UE.USPFunctionLibrary and type(UE.USPFunctionLibrary.GetCurrentWorld) == "function" then
      ok, w = pcall(UE.USPFunctionLibrary.GetCurrentWorld)
      if ok and w then return w end
    end
    if _SP and _SP.GameInstance and _SP.GameInstance.GetWorld then
      ok, w = pcall(function() return _SP.GameInstance:GetWorld() end)
      if ok and w then return w end
    end
    return nil
  end

  local function apply_sun(mode)
    if mode < 1 then return end
    local world = find_world()
    if not world then return end
    local ok_dl, dl = pcall(function() return UE.ADirectionalLight.StaticClass() end)
    local ok_dc, dc = pcall(function() return UE.UDirectionalLightComponent.StaticClass() end)
    if not (ok_dl and ok_dc and dl and dc) then return end
    local gs = UE.UGameplayStatics
    if not (gs and gs.GetAllActorsOfClass) then return end
    local ok_a, actors = pcall(function() return gs.GetAllActorsOfClass(world, dl) end)
    if not (ok_a and actors) then return end
    local n = 0
    if actors.Length then n = actors:Length() end
    for i = 1, n do
      local act = nil
      pcall(function() act = actors:Get(i) end)
      if act then
        local comp = nil
        pcall(function() comp = act.LightComponent end)
        if not comp then
          pcall(function() comp = act:GetComponentByClass(dc) end)
        end
        if comp then
          local casc = (mode >= 2) and 6 or 4
          local dist = (mode >= 2) and 30000.0 or 15000.0
          pcall(function() comp.bUseCascadeDistributionExponent = true end)
          pcall(function() comp:SetDynamicShadowCascades(casc) end)
          pcall(function() comp:SetDynamicShadowDistanceMovableLight(dist) end)
          pcall(function() comp:SetDynamicShadowDistanceStationaryLight(dist) end)
          pcall(function() comp:SetCascadeDistributionExponent(3.0) end)
          pcall(function() comp:SetCascadeTransitionFraction(0.15) end)
          pcall(function() comp.bEnableDistantShadow = true end)
          pcall(function() comp.FarShadowCascadeCount = 4 end)
          pcall(function() comp.FarShadowDistance = 80000.0 end)
          local md
          if mode >= 2 then
            md = { 2000.0, 5000.0, 11000.0, 22000.0, 40000.0, 75000.0 }
          else
            md = { 1500.0, 4000.0, 9000.0, 18000.0, 32000.0, 50000.0 }
          end
          for idx = 0, 5 do
            pcall(function() comp:SetCascadeManualDistancesByIndex(idx, md[idx + 1]) end)
          end
        end
      end
    end
  end

  -- ===== 节拍：只在配置有变化时批量应用；平时每秒只抽检 8 个 =====
  local dss = _SP.DynamicScaleSystem
  local in_ov = false
  local last_tick = -10

  local function do_tick()
    local now = os.clock()
    if now - last_tick < 1.0 then return end
    last_tick = now
    _G.__spc_ticks = (_G.__spc_ticks or 0) + 1
    pcall(function()
      local f = io.open(CFG, "r")
      if not f then return end
      local txt = f:read("*all")
      f:close()
      if not txt or #txt == 0 then return end
      if txt ~= last_txt then
        last_txt = txt
        parse(txt)
        apply_changes()
        good = count_good()
        if sunMode >= 1 then apply_sun(sunMode) end
      else
        if total > 0 then
          for j = 1, 8 do
            verify_i = verify_i % total + 1
            local k = items[verify_i][1]
            local v = items[verify_i][2]
            local exp = tonumber(v)
            if exp then
              local cur = read_cv(k)
              if not (cur and near(cur, exp)) then
                pcall(function() setcv(k .. " " .. v) end)
              end
            end
          end
        end
      end
      local sf = io.open(STATUS, "w")
      if sf then
        sf:write(string.format("已生效 %d/%d t%d", good, total, _G.__spc_ticks or 0))
        sf:close()
      end
    end)
  end

  -- 不再使用 debug.sethook：Lua 计数钩子会给游戏虚拟机全局加开销（卡顿），
  -- 节拍改由 DynamicScaleSystem 的几个入口函数调用 do_tick 触发
  pcall(function()
    local df = io.open(BASE .. "spc_diag.txt", "w")
    if df then
      df:write("ver=" .. LUA_VER .. " sethook=off\n")
      df:close()
    end
  end)

  if dss.GetScalePlatform and not dss.__spc_gp_hooked then
    dss.__spc_gp_hooked = true
    local orig_gp = dss.GetScalePlatform
    dss.GetScalePlatform = function(self, ...)
      do_tick()
      local r = orig_gp(self, ...)
      if (not in_ov) and npcLvl == 1 then
        if type(r) == "string" then return "PC" end
        local pc = UE and UE.EDynamicScalePlatform and UE.EDynamicScalePlatform.PC
        if pc ~= nil then return pc end
      end
      return r
    end
  end

  if dss._onGameSettingChanged and not dss.__spc_gs_hooked then
    dss.__spc_gs_hooked = true
    local orig_gs = dss._onGameSettingChanged
    dss._onGameSettingChanged = function(self, ...)
      do_tick()
      local r = orig_gs(self, ...)
      if (not in_ov) and npcLvl >= 1 and npcLvl <= 5 and self._currentScaleLevel ~= npcLvl then
        in_ov = true
        self._currentScaleLevel = npcLvl
        if self._onCurrentScaleLevelChanged then pcall(self._onCurrentScaleLevelChanged, self) end
        in_ov = false
      end
      return r
    end
  end

  if dss._onCurrentScaleLevelChanged and not dss.__spc_ch_hooked then
    dss.__spc_ch_hooked = true
    local orig_ch = dss._onCurrentScaleLevelChanged
    dss._onCurrentScaleLevelChanged = function(self, ...)
      do_tick()
      if (not in_ov) and npcLvl >= 1 and npcLvl <= 5 and self._currentScaleLevel ~= npcLvl then
        in_ov = true
        self._currentScaleLevel = npcLvl
        local ok, r = pcall(orig_ch, self, ...)
        in_ov = false
        return r
      end
      return orig_ch(self, ...)
    end
  end

  if dss.UpdateCurrentScaleLevelForPS5 and not dss.__spc_ps5_hooked then
    dss.__spc_ps5_hooked = true
    local orig_ps5 = dss.UpdateCurrentScaleLevelForPS5
    dss.UpdateCurrentScaleLevelForPS5 = function(self, lvl, ...)
      do_tick()
      if (not in_ov) and npcLvl >= 1 and npcLvl <= 5 then
        in_ov = true
        local ok, r = pcall(orig_ps5, self, npcLvl, ...)
        in_ov = false
        if ok then return r end
      end
      return orig_ps5(self, lvl, ...)
    end
  end

  do_tick()
  if npcLvl >= 1 and npcLvl <= 5 then
    dss._currentScaleLevel = npcLvl
    if dss._onCurrentScaleLevelChanged then pcall(dss._onCurrentScaleLevelChanged, dss) end
  end

  _G.__spc_role_installed = true
end)
)LUA";

// ------------------------------------------------------------
// 全局状态
// ------------------------------------------------------------
static bool g_is_target = false;
static uint8_t *g_dex = nullptr;
static size_t g_dex_size = 0;
static char *g_lua = nullptr;
static size_t g_lua_len = 0;
static jclass g_main_cls = nullptr;
static jmethodID g_on_import = nullptr;
static jmethodID g_on_export = nullptr;
static void (*g_orig_act_result)(JNIEnv *, jobject, jobject, jint, jint, jobject) = nullptr;
static JavaVM *g_vm = nullptr;

static uintptr_t g_lib_base = 0;
static void *g_tramp = nullptr;
typedef int (*lua_load_ft)(void *, const char *, size_t, const char *, const char *);
typedef int (*lua_pcallk_ft)(void *, int, int, int, long, void *);
static lua_load_ft g_orig_load = nullptr;
static lua_pcallk_ft g_pcallk = nullptr;
static bool g_lua_hooked = false;
static bool g_script_ok = false;
static uint64_t g_last_try_ms = 0;

static uint64_t now_ms() {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t) ts.tv_sec * 1000ULL + (uint64_t) ts.tv_nsec / 1000000ULL;
}

// ------------------------------------------------------------
// Lua 钩子
// ------------------------------------------------------------
extern "C" int spc_lua_load_hook(void *L, const char *buf, size_t sz,
                                 const char *name, const char *mode) {
    lua_load_ft f = g_orig_load;
    if (!f) return -1;
    int r = f(L, buf, sz, name, mode);
    if (r == 0 && !g_script_ok) {
        if (g_pcallk) {
            uint64_t t = now_ms();
            if (t - g_last_try_ms >= 700) {
                g_last_try_ms = t;
                if (access(STATUS_FILE, F_OK) == 0) {
                    g_script_ok = true;
                } else {
                    if (g_lua && g_lua_len > 0 &&
                        f(L, g_lua, g_lua_len, "@spc_role", nullptr) == 0) {
                        g_pcallk(L, 0, 0, 0, 0, nullptr);
                    }
                }
            }
        }
    }
    return r;
}

static uintptr_t find_lib_unreal() {
    uintptr_t base = 0;
    dl_iterate_phdr([](struct dl_phdr_info *info, size_t, void *data) -> int {
        if (info->dlpi_name && strstr(info->dlpi_name, "libUnreal.so")) {
            *(uintptr_t *) data = (uintptr_t) info->dlpi_addr;
            return 1;
        }
        return 0;
    }, &base);
    return base;
}

static bool install_lua_hook() {
    if (g_lua_hooked) return true;
    if (!g_lib_base) g_lib_base = find_lib_unreal();
    if (!g_lib_base) return false;

    uint32_t *p = (uint32_t *) (g_lib_base + RVA_LUA_LOADBUFFERX);
    // 期望的国服 luaL_loadbufferx 前四条指令（sub sp / stp / add / str）
    if (p[0] != 0xd10183ffu || p[1] != 0xa9057bfdu ||
        p[2] != 0x910143fdu || p[3] != 0xd53bd048u) {
        LOGE("luaL_loadbufferx 入口指令不匹配: %08x %08x %08x %08x", p[0], p[1], p[2], p[3]);
        g_lib_base = 0;
        return false;
    }

    long ps = sysconf(_SC_PAGESIZE);
    void *page = mmap(nullptr, (size_t) ps, PROT_READ | PROT_WRITE | PROT_EXEC,
                      MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (page == MAP_FAILED) {
        LOGE("trampoline mmap 失败: %d", errno);
        return false;
    }
    uint32_t *tp = (uint32_t *) page;
    for (int i = 0; i < 4; i++) tp[i] = p[i];
    tp[4] = 0x58000050u; // ldr x16, #8
    tp[5] = 0xd61f0200u; // br x16
    *(uint64_t *) (&tp[6]) = (uint64_t) (g_lib_base + RVA_LUA_LOADBUFFERX + 16);
    __builtin___clear_cache((char *) page, (char *) page + (size_t) ps);
    g_tramp = page;
    g_orig_load = (lua_load_ft) page;
    g_pcallk = (lua_pcallk_ft) (g_lib_base + RVA_LUA_PCALLK);

    uintptr_t pg = ((uintptr_t) p) & ~((uintptr_t) ps - 1);
    if (mprotect((void *) pg, (size_t) ps, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        LOGE("mprotect 失败: %d", errno);
        return false;
    }
    p[0] = 0x58000050u;
    p[1] = 0xd61f0200u;
    *(uint64_t *) (&p[2]) = (uint64_t) &spc_lua_load_hook;
    __builtin___clear_cache((char *) p, (char *) p + 16);
    mprotect((void *) pg, (size_t) ps, PROT_READ | PROT_EXEC);
    g_lua_hooked = true;
    LOGI("Lua 钩子已安装 base=%p", (void *) g_lib_base);
    return true;
}

// ------------------------------------------------------------
// JNI：读取 ActivityThread.mActivities 拿 Activity
// ------------------------------------------------------------
static jobject find_activity(JNIEnv *env) {
    jclass at = env->FindClass("android/app/ActivityThread");
    if (!at) { env->ExceptionClear(); return nullptr; }
    jmethodID cur = env->GetStaticMethodID(at, "currentActivityThread", "()Landroid/app/ActivityThread;");
    if (!cur) { env->ExceptionClear(); return nullptr; }
    jobject atObj = env->CallStaticObjectMethod(at, cur);
    if (env->ExceptionCheck()) { env->ExceptionClear(); return nullptr; }
    if (!atObj) return nullptr;
    jfieldID fActs = env->GetFieldID(at, "mActivities", "Landroid/util/ArrayMap;");
    if (!fActs) { env->ExceptionClear(); return nullptr; }
    jobject map = env->GetObjectField(atObj, fActs);
    if (!map) return nullptr;
    jclass mapCls = env->GetObjectClass(map);
    jfieldID fArr = env->GetFieldID(mapCls, "mArray", "[Ljava/lang/Object;");
    jfieldID fSize = env->GetFieldID(mapCls, "mSize", "I");
    if (!fArr || !fSize) { env->ExceptionClear(); return nullptr; }
    jint sz = env->GetIntField(map, fSize);
    jobjectArray arr = (jobjectArray) env->GetObjectField(map, fArr);
    if (!arr) return nullptr;
    jobject found = nullptr;
    for (int i = 0; i < sz && !found; i++) {
        jobject rec = env->GetObjectArrayElement(arr, i * 2 + 1);
        if (!rec) continue;
        jclass rc = env->GetObjectClass(rec);
        jfieldID fa = env->GetFieldID(rc, "activity", "Landroid/app/Activity;");
        if (fa) {
            jobject act = env->GetObjectField(rec, fa);
            if (act) found = env->NewGlobalRef(act);
        }
        env->DeleteLocalRef(rc);
        env->DeleteLocalRef(rec);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }
    return found;
}

static void spc_native_on_activity_result(JNIEnv *env, jobject thiz, jobject activity,
                                             jint req, jint res, jobject intent);

static void spc_exec_console(JNIEnv *env, jclass, jobject activity, jstring cmd);

// ------------------------------------------------------------
// JNI：以内存 dex 加载我们的界面类并调用 Main.start(Activity, moduleDir)
// ------------------------------------------------------------
static bool start_java(JNIEnv *env, jobject activity) {
    if (!g_dex || g_dex_size == 0) { LOGE("dex 数据为空"); return false; }
    jobject bb = env->NewDirectByteBuffer(g_dex, (jlong) g_dex_size);
    if (!bb) { env->ExceptionClear(); return false; }
    jclass clCL = env->FindClass("java/lang/ClassLoader");
    jmethodID getSys = env->GetStaticMethodID(clCL, "getSystemClassLoader",
                                              "()Ljava/lang/ClassLoader;");
    jobject sysCL = env->CallStaticObjectMethod(clCL, getSys);
    jclass imcl = env->FindClass("dalvik/system/InMemoryDexClassLoader");
    jmethodID ctor = env->GetMethodID(imcl, "<init>",
                                      "(Ljava/nio/ByteBuffer;Ljava/lang/ClassLoader;)V");
    jobject cl = env->NewObject(imcl, ctor, bb, sysCL);
    if (!cl) { env->ExceptionClear(); LOGE("InMemoryDexClassLoader 创建失败"); return false; }
    jmethodID loadClass = env->GetMethodID(clCL, "loadClass",
                                           "(Ljava/lang/String;)Ljava/lang/Class;");
    jstring name = env->NewStringUTF("com.eta.spc.Main");
    jclass mainCls = (jclass) env->CallObjectMethod(cl, loadClass, name);
    if (!mainCls) { env->ExceptionClear(); LOGE("Main 类加载失败"); return false; }
    {
        JNINativeMethod nm;
        nm.name = (char *) "nativeExecConsole";
        nm.signature = (char *) "(Landroid/app/Activity;Ljava/lang/String;)V";
        nm.fnPtr = (void *) spc_exec_console;
        env->RegisterNatives(mainCls, &nm, 1);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }
    g_main_cls = (jclass) env->NewGlobalRef(mainCls);
    g_on_import = env->GetStaticMethodID(mainCls, "onImportPicked", "(Ljava/lang/String;)V");
    g_on_export = env->GetStaticMethodID(mainCls, "onExportPicked", "(Ljava/lang/String;)V");
    if (env->ExceptionCheck()) env->ExceptionClear();
    jmethodID start = env->GetStaticMethodID(mainCls, "start",
                                             "(Landroid/app/Activity;Ljava/lang/String;)V");
    if (!start) { env->ExceptionClear(); LOGE("Main.start 未找到"); return false; }
    jstring dir = env->NewStringUTF(MOD_DIR);
    env->CallStaticVoidMethod(mainCls, start, activity, dir);
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        LOGE("Main.start 执行异常");
        return false;
    }
    LOGI("界面入口已拉起");
    return true;
}

typedef void (*game_console_ft)(JNIEnv *, jobject, jstring);

// Java 侧滑条松手后直调：把 "cvar value" 交给游戏自己的 nativeConsoleCommand
static void spc_exec_console(JNIEnv *env, jclass, jobject activity, jstring cmd) {
    if (!env || !activity || !cmd) return;
    static game_console_ft fn = nullptr;
    static bool tried = false;
    if (!tried) {
        tried = true;
        void *h = dlopen("libUnreal.so", RTLD_NOLOAD | RTLD_NOW);
        if (!h) h = dlopen("libUnreal.so", RTLD_NOW);
        if (h) fn = (game_console_ft) dlsym(h, "Java_com_epicgames_unreal_GameActivity_nativeConsoleCommand");
        if (!fn) fn = (game_console_ft) dlsym(RTLD_DEFAULT, "Java_com_epicgames_unreal_GameActivity_nativeConsoleCommand");
        if (!fn) LOGE("nativeConsoleCommand 符号未找到");
        else LOGI("nativeConsoleCommand = %p", (void *) fn);
    }
    if (!fn) return;
    fn(env, activity, cmd);
    if (env->ExceptionCheck()) env->ExceptionClear();
}

typedef void (*act_result_ft)(JNIEnv *, jobject, jobject, jint, jint, jobject);

// 等 Activity 出现后在 app 进程里用 RegisterNatives 钩 nativeOnActivityResult，
// 不能在 preAppSpecialize 里调 hookJniNativeMethods（GameActivity 此时还没加载，
// FindClass 失败留下的 pending exception 会让部分 ART 在 postForkChild 直接 abort）
static bool g_act_hooked = false;

static void install_activity_result_hook(JNIEnv *env, jobject activity) {
    if (g_act_hooked || !env || !activity) return;
    void *h = dlopen("libUnreal.so", RTLD_NOLOAD | RTLD_NOW);
    if (!h) return; // 等 libUnreal.so 加载后再试
    act_result_ft orig = (act_result_ft) dlsym(h, "Java_com_epicgames_unreal_GameActivity_nativeOnActivityResult");
    if (!orig) orig = (act_result_ft) dlsym(RTLD_DEFAULT, "Java_com_epicgames_unreal_GameActivity_nativeOnActivityResult");
    if (!orig) return;
    jclass cls = env->GetObjectClass(activity);
    if (!cls) { if (env->ExceptionCheck()) env->ExceptionClear(); return; }
    JNINativeMethod hm;
    hm.name = (char *) "nativeOnActivityResult";
    hm.signature = (char *) "(Lcom/epicgames/unreal/GameActivity;IILandroid/content/Intent;)V";
    hm.fnPtr = (void *) spc_native_on_activity_result;
    if (env->RegisterNatives(cls, &hm, 1) != 0) {
        LOGE("RegisterNatives nativeOnActivityResult 失败");
        if (env->ExceptionCheck()) env->ExceptionClear();
        return;
    }
    g_orig_act_result = orig;
    g_act_hooked = true;
    LOGI("nativeOnActivityResult 钩子已安装（post-load）");
}

// 拦截 SAF 选文件的结果：requestCode=0x5350 时把 Uri 交给 Java 的 onImportPicked
static void spc_native_on_activity_result(JNIEnv *env, jobject thiz, jobject activity,
                                           jint req, jint res, jobject intent) {
    if (req == 0x5350 || req == 0x5351) {
        if (intent && g_main_cls) {
            jclass ic = env->GetObjectClass(intent);
            jmethodID gd = ic ? env->GetMethodID(ic, "getData", "()Landroid/net/Uri;") : nullptr;
            jobject uri = gd ? env->CallObjectMethod(intent, gd) : nullptr;
            if (uri) {
                jclass uc = env->GetObjectClass(uri);
                jmethodID ts = uc ? env->GetMethodID(uc, "toString", "()Ljava/lang/String;") : nullptr;
                if (ts) {
                    jstring js = (jstring) env->CallObjectMethod(uri, ts);
                    if (js) {
                        if (req == 0x5350 && g_on_import)
                            env->CallStaticVoidMethod(g_main_cls, g_on_import, js);
                        else if (req == 0x5351 && g_on_export)
                            env->CallStaticVoidMethod(g_main_cls, g_on_export, js);
                    }
                }
            }
            if (env->ExceptionCheck()) env->ExceptionClear();
        }
    }
    if (g_orig_act_result)
        g_orig_act_result(env, thiz, activity, req, res, intent);
}

// ------------------------------------------------------------
// 工作线程
// ------------------------------------------------------------
static void *worker(void *) {
    JNIEnv *env = nullptr;
    if (!g_vm) return nullptr;
    JavaVMAttachArgs args;
    args.version = JNI_VERSION_1_6;
    args.name = (char *) "spc-role";
    args.group = nullptr;
    if (g_vm->AttachCurrentThread(&env, &args) != JNI_OK) return nullptr;

    // 1) 等 Activity 出现并挂界面
    for (int i = 0; i < 900; i++) {
        jobject act = find_activity(env);
        if (act) {
            install_activity_result_hook(env, act);
            if (start_java(env, act)) break;
        }
        usleep(200 * 1000);
    }

    // 2) 等 libUnreal.so 出现并安装 Lua 钩子
    for (int i = 0; i < 1200 && !g_lua_hooked; i++) {
        install_lua_hook();
        if (!g_lua_hooked) usleep(100 * 1000);
    }

    g_vm->DetachCurrentThread();
    return nullptr;
}

// ------------------------------------------------------------
// Zygisk 模块入口
// ------------------------------------------------------------
class RolePlusModule : public zygisk::ModuleBase {
public:
    void onLoad(zygisk::Api *zygiskApi, JNIEnv *jniEnv) override {
        api = zygiskApi;
        env = jniEnv;
        if (env) env->GetJavaVM(&g_vm);
    }

    void preAppSpecialize(zygisk::AppSpecializeArgs *args) override {
        g_is_target = false;
        if (!args || !args->nice_name) return;
        const char *nm = env->GetStringUTFChars(args->nice_name, nullptr);
        if (nm) {
            g_is_target = (strcmp(nm, PKG) == 0);
            env->ReleaseStringUTFChars(args->nice_name, nm);
        }
        if (!g_is_target) {
            api->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }
        // 以 zygote 权限读取类 dex，fork 后的子进程直接可用
        int fd = open(DEX_PATH, O_RDONLY);
        if (fd < 0) {
            int modfd = api->getModuleDir();
            if (modfd >= 0) fd = openat(modfd, "classes.dex", O_RDONLY);
        }
        if (fd >= 0) {
            struct stat st;
            if (fstat(fd, &st) == 0 && st.st_size > 0 && st.st_size < 4 * 1024 * 1024) {
                uint8_t *buf = (uint8_t *) malloc((size_t) st.st_size);
                if (buf) {
                    ssize_t got = 0;
                    while (got < st.st_size) {
                        ssize_t n = read(fd, buf + got, (size_t) st.st_size - got);
                        if (n <= 0) break;
                        got += n;
                    }
                    if (got == st.st_size) {
                        g_dex = buf;
                        g_dex_size = (size_t) got;
                    } else {
                        free(buf);
                    }
                }
            }
            close(fd);
        } else {
            LOGE("读取 classes.dex 失败: %d", errno);
        }
        // 优先读取模块目录的 roleplus.lua；没有就用内嵌脚本
        g_lua = (char *) LUA_SCRIPT;
        g_lua_len = sizeof(LUA_SCRIPT) - 1;
        int lf = open("/data/adb/modules/spc_roleplus/roleplus.lua", O_RDONLY);
        if (lf < 0) {
            int mfd = api->getModuleDir();
            if (mfd >= 0) lf = openat(mfd, "roleplus.lua", O_RDONLY);
        }
        if (lf < 0) LOGE("roleplus.lua 读取失败(%d)，使用内嵌脚本", errno);
        if (lf >= 0) {
            struct stat lst;
            if (fstat(lf, &lst) == 0 && lst.st_size > 0 && lst.st_size < 1024 * 1024) {
                char *lb = (char *) malloc((size_t) lst.st_size + 1);
                if (lb) {
                    ssize_t lg = 0;
                    while (lg < lst.st_size) {
                        ssize_t n = read(lf, lb + lg, (size_t) lst.st_size - lg);
                        if (n <= 0) break;
                        lg += n;
                    }
                    if (lg > 0) { lb[lg] = 0; g_lua = lb; g_lua_len = (size_t) lg; }
                    else free(lb);
                }
            }
            close(lf);
        }
    }

    void postAppSpecialize(const zygisk::AppSpecializeArgs *) override {
        if (!g_is_target) return;
        pthread_t th;
        if (pthread_create(&th, nullptr, worker, nullptr) == 0) {
            pthread_detach(th);
        }
    }

private:
    zygisk::Api *api = nullptr;
    JNIEnv *env = nullptr;
};

REGISTER_ZYGISK_MODULE(RolePlusModule)
