package com.eta.spc;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.HashMap;
import java.util.Locale;

/**
 * 银城 · 角色画质 (原创)
 * 琥珀金 / 暖黑 配色，左中布局；长按悬浮球隐藏。
 */
public final class Main {
    static final String DIR = "/data/data/com.happyelements.silverpalace/files/";
    static final String CFG = DIR + "spc_profile.cfg";
    static final String STATE = DIR + "spc_state.cfg";
    static final String STATUS = DIR + "spc_status.txt";
    static final String HIDDEN = DIR + "spc_ui_hidden";
    static final String EXT_DIR = "/storage/emulated/0/Android/data/com.happyelements.silverpalace/files/";
    static final String HIDDEN_EXT = EXT_DIR + "spc_ui_hidden";
    static final String EXPORT_PATH = EXT_DIR + "spc_export.cfg";

    // 配色：暖黑 + 琥珀金（与旧作者深蓝/青色区分）
    static final int ACCENT = 0xFFE8A33D;
    static final int ACCENT_DIM = 0xFF8A6A2E;
    static final int BG_DARK = 0xF2181512;
    static final int TXT_MAIN = 0xFFFFF3DA;
    static final int TXT_SUB = 0xFFCFC0A0;
    static final int TXT_TIP = 0xFF8C8068;

    static Activity sAct;
    static Handler sHandler;
    static TextView sStatusView;
    static View sPanel;
    static TextView sBall;
    static boolean sStarted = false;
    static final int N_SLIDERS = 25;
    static SeekBar[] sBars = new SeekBar[N_SLIDERS];

    // ---- 滑块状态（进度索引）----
    static int cEnabled = 1;     // 1=模块生效 0=恢复原版(不生效)
    static int cFlag = 1;        // 旗舰画质解锁 0/1
    static int cRender = 20;     // 渲染缩放: 50 + 5*i  -> 150%
    static int cTex = 4;         // 贴图: 0..4
    static int cShRes = 1;       // 阴影分辨率: {1024,2048,4096,8128,16384}
    static int cShDetail = 3;    // 阴影细节: 0..4
    static int cShDist = 2;      // 阴影距离: 0.5 + 0.25*i -> 1.0x
    static int cShCasc = 1;      // 阴影级联数: 1 + i -> 2
    static int cShTrans = 2;     // 阴影级联扩散: 0.5 + 0.25*i -> 1.0x
    static int cSun = 0;         // 太阳级联阴影: 0关 1=150m/4级 2=300m/6级
    static int cAA = 3;          // 抗锯齿: 0关 1FXAA 2TAA 3TSR
    static int cSharpen = 12;    // 锐化: 0.1*i -> 1.2
    static int cFps = 8;         // 帧率上限: 20 + 5*i -> 60
    static int cView = 4;        // 世界视距: 0.5 + 0.25*i -> 1.5x
    static int cFoliage = 0;     // 植被距离: 0.5 + 0.25*i -> 0.5x
    static int cGrass = 0;       // 草地密度: 0.2 + 0.1*i -> 0.2x
    static int cAF = 2;          // AF: {1,4,8,16} -> 8
    static int cSSR = 0;         // SSR: 0..4
    static int cFx = 1;          // 粒子与特效: 0..3
    static int cNQ = 0;          // Niagara 质量覆盖: 0自动 1低 2中
    static int cLight = 2;       // 灯光与辉光: 0..3
    static int cNpc = 0;         // NPC 与车流距离: 0..3
    static int cClouds = 0;      // 体积云: 0/1
    static int cBright = 25;     // 亮度: 0..100
    static int cSat = 70;        // 饱和度: 0..100
    static int cCont = 70;       // 对比度: 0..100
    static int sBallRight = -1;
    static int sBallTop = -1;
    static int sPanLeft = -1;
    static int sPanTop = -1;
    static int sPanW = -1;
    static int sPanH = -1;

    public static native void nativeExecConsole(Activity act, String cmd);

    static String sLastCfg = null;

    private Main() {}

    // ------------------------------------------------------------
    public static void start(final Activity act, final String modDir) {
        if (sStarted) return;
        sStarted = true;
        sAct = act;
        sHandler = new Handler(Looper.getMainLooper());
        try {
            // 关键：清掉上次会话遗留的 spc_status.txt，
            // 否则 native 侧会误判“Lua 已安装”而跳过注入
            new File(STATUS).delete();
        } catch (Throwable t) {
        }
        try {
            if (new File(HIDDEN).exists() || new File(HIDDEN_EXT).exists()) {
                Log.i("SpcRoleJ", "hidden flag -> skip ui");
                return;
            }
            readState();
            writeCfg();
        } catch (Throwable t) {
            Log.e("SpcRoleJ", "start io err", t);
        }
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    buildUi(act);
                    Log.i("SpcRoleJ", "ui built ok");
                } catch (Throwable t) {
                    Log.e("SpcRoleJ", "buildUi failed", t);
                }
            }
        }, 900);
        startStatusLoop();
        startResGuard();
    }

    static int screenPct() {
        double sc = (50 + cRender * 5) / 100.0;
        return (int) Math.round(Math.sqrt(sc) * 100.0);
    }

    // 游戏在加速跑/骑马时会临时把 r.ScreenPercentage 压到 100、r.Mobile.DesiredResY 设成 1080，
    // 这里每 500ms 把配置里的分辨率参数拉回来，防止画面变糊。
    static int sResTick = 0;

    static void startResGuard() {
        if (sHandler == null) return;
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    if (cEnabled == 1 && sAct != null) {
                        int pct = screenPct();
                        nativeExecConsole(sAct, "r.ScreenPercentage " + pct);
                        nativeExecConsole(sAct, "r.Mobile.DesiredResX 0");
                        nativeExecConsole(sAct, "r.Mobile.DesiredResY 0");
                        sResTick++;
                        if ((sResTick & 3) == 0) {
                            float sc = (50 + cRender * 5) / 100.0f;
                            nativeExecConsole(sAct, "r.MobileContentScaleFactor "
                                    + String.format(Locale.US, "%.2f", sc));
                            nativeExecConsole(sAct, "r.DynamicRes.OperationMode 0");
                            nativeExecConsole(sAct, "r.SecondaryScreenPercentage.GameViewport 100");
                        }
                    }
                } catch (Throwable t) {
                }
                if (sHandler != null) sHandler.postDelayed(this, 500);
            }
        }, 1500);
    }

    static void startStatusLoop() {
        if (sHandler == null) return;
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    if (sStatusView != null) {
                        String s = readText(STATUS);
                        if (s != null && s.length() > 0) sStatusView.setText("✓ " + s.trim());
                    }
                } catch (Throwable t) {
                }
                if (sHandler != null) sHandler.postDelayed(this, 2000);
            }
        }, 1500);
    }

    static String readText(String path) {
        try {
            BufferedReader br = new BufferedReader(new FileReader(path));
            String line = br.readLine();
            br.close();
            return line;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------
    static void readState() {
        try {
            File f = new File(STATE);
            if (!f.exists()) return;
            BufferedReader br = new BufferedReader(new FileReader(f));
            String line;
            while ((line = br.readLine()) != null) {
                int p = line.indexOf('=');
                if (p <= 0) continue;
                String k = line.substring(0, p).trim();
                int v;
                try {
                    v = Integer.parseInt(line.substring(p + 1).trim());
                } catch (Throwable t) {
                    continue;
                }
                if (k.equals("enabled")) cEnabled = v;
                else if (k.equals("flag")) cFlag = v;
                else if (k.equals("render")) cRender = v;
                else if (k.equals("tex")) cTex = v;
                else if (k.equals("shRes")) cShRes = v;
                else if (k.equals("shDetail")) cShDetail = v;
                else if (k.equals("shDist")) cShDist = v;
                else if (k.equals("shCasc")) cShCasc = v;
                else if (k.equals("shTrans")) cShTrans = v;
                else if (k.equals("sun")) cSun = v;
                else if (k.equals("aa")) cAA = v;
                else if (k.equals("sharpen")) cSharpen = v;
                else if (k.equals("fps")) cFps = v;
                else if (k.equals("view")) cView = v;
                else if (k.equals("foliage")) cFoliage = v;
                else if (k.equals("grass")) cGrass = v;
                else if (k.equals("af")) cAF = v;
                else if (k.equals("ssr")) cSSR = v;
                else if (k.equals("fx")) cFx = v;
                else if (k.equals("nq")) cNQ = v;
                else if (k.equals("light")) cLight = v;
                else if (k.equals("npc")) cNpc = v;
                else if (k.equals("clouds")) cClouds = v;
                else if (k.equals("bright")) cBright = v;
                else if (k.equals("sat")) cSat = v;
                else if (k.equals("cont")) cCont = v;
                else if (k.equals("ballR")) sBallRight = v;
                else if (k.equals("ballT")) sBallTop = v;
                else if (k.equals("panL")) sPanLeft = v;
                else if (k.equals("panT")) sPanTop = v;
                else if (k.equals("panW")) sPanW = v;
                else if (k.equals("panH")) sPanH = v;
            }
            br.close();
            clampStates();
        } catch (Throwable t) {
        }
    }

    static int cl(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static int clampI(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static void clampStates() {
        cEnabled = cl(cEnabled, 0, 1);
        cFlag = cl(cFlag, 0, 1);
        cRender = cl(cRender, 0, 30);
        cTex = cl(cTex, 0, 4);
        cShRes = cl(cShRes, 0, 4);
        cShDetail = cl(cShDetail, 0, 4);
        cShDist = cl(cShDist, 0, 14);
        cShCasc = cl(cShCasc, 0, 5);
        cShTrans = cl(cShTrans, 0, 14);
        cSun = cl(cSun, 0, 2);
        cAA = cl(cAA, 0, 3);
        cSharpen = cl(cSharpen, 0, 30);
        cFps = cl(cFps, 0, 25);
        cView = cl(cView, 0, 38);
        cFoliage = cl(cFoliage, 0, 38);
        cGrass = cl(cGrass, 0, 48);
        cAF = cl(cAF, 0, 3);
        cSSR = cl(cSSR, 0, 4);
        cFx = cl(cFx, 0, 3);
        cNQ = cl(cNQ, 0, 2);
        cLight = cl(cLight, 0, 3);
        cNpc = cl(cNpc, 0, 3);
        cClouds = cl(cClouds, 0, 1);
        cBright = cl(cBright, 0, 100);
        cSat = cl(cSat, 0, 100);
        cCont = cl(cCont, 0, 100);
    }

    static String stateText() {
        return "enabled=" + cEnabled + "\n" +
               "flag=" + cFlag + "\n" +
               "render=" + cRender + "\n" +
               "tex=" + cTex + "\n" +
               "shRes=" + cShRes + "\n" +
               "shDetail=" + cShDetail + "\n" +
               "shDist=" + cShDist + "\n" +
               "shCasc=" + cShCasc + "\n" +
               "shTrans=" + cShTrans + "\n" +
               "sun=" + cSun + "\n" +
               "aa=" + cAA + "\n" +
               "sharpen=" + cSharpen + "\n" +
               "fps=" + cFps + "\n" +
               "view=" + cView + "\n" +
               "foliage=" + cFoliage + "\n" +
               "grass=" + cGrass + "\n" +
               "af=" + cAF + "\n" +
               "ssr=" + cSSR + "\n" +
               "fx=" + cFx + "\n" +
               "nq=" + cNQ + "\n" +
               "light=" + cLight + "\n" +
               "npc=" + cNpc + "\n" +
               "clouds=" + cClouds + "\n" +
               "bright=" + cBright + "\n" +
               "sat=" + cSat + "\n" +
               "cont=" + cCont + "\n" +
               "ballR=" + sBallRight + "\n" +
               "ballT=" + sBallTop + "\n" +
               "panL=" + sPanLeft + "\n" +
               "panT=" + sPanTop + "\n" +
               "panW=" + sPanW + "\n" +
               "panH=" + sPanH + "\n";
    }

    // 解析导入文本的“数值配置”部分并写进当前字段；成功返回 true
    static boolean applyStateText(String txt) {
        int hit = 0;
        for (String line : txt.split("\n")) {
            int p = line.indexOf('=');
            if (p <= 0) continue;
            String k = line.substring(0, p).trim();
            int v;
            try {
                v = Integer.parseInt(line.substring(p + 1).trim());
            } catch (Throwable t) {
                continue;
            }
            if (k.equals("enabled")) { cEnabled = v; hit++; }
            else if (k.equals("flag")) { cFlag = v; hit++; }
            else if (k.equals("render")) { cRender = v; hit++; }
            else if (k.equals("tex")) { cTex = v; hit++; }
            else if (k.equals("shRes")) { cShRes = v; hit++; }
            else if (k.equals("shDetail")) { cShDetail = v; hit++; }
            else if (k.equals("shDist")) { cShDist = v; hit++; }
            else if (k.equals("shCasc")) { cShCasc = v; hit++; }
            else if (k.equals("shTrans")) { cShTrans = v; hit++; }
            else if (k.equals("sun")) { cSun = v; hit++; }
            else if (k.equals("aa")) { cAA = v; hit++; }
            else if (k.equals("sharpen")) { cSharpen = v; hit++; }
            else if (k.equals("fps")) { cFps = v; hit++; }
            else if (k.equals("view")) { cView = v; hit++; }
            else if (k.equals("foliage")) { cFoliage = v; hit++; }
            else if (k.equals("grass")) { cGrass = v; hit++; }
            else if (k.equals("af")) { cAF = v; hit++; }
            else if (k.equals("ssr")) { cSSR = v; hit++; }
            else if (k.equals("fx")) { cFx = v; hit++; }
            else if (k.equals("nq")) { cNQ = v; hit++; }
            else if (k.equals("light")) { cLight = v; hit++; }
            else if (k.equals("npc")) { cNpc = v; hit++; }
            else if (k.equals("clouds")) { cClouds = v; hit++; }
            else if (k.equals("bright")) { cBright = v; hit++; }
            else if (k.equals("sat")) { cSat = v; hit++; }
            else if (k.equals("cont")) { cCont = v; hit++; }
        }
        return hit > 0;
    }

    static void writeState() {
        try {
            FileWriter w = new FileWriter(STATE);
            w.write("enabled=" + cEnabled + "\n");
            w.write("flag=" + cFlag + "\n");
            w.write("render=" + cRender + "\n");
            w.write("tex=" + cTex + "\n");
            w.write("shRes=" + cShRes + "\n");
            w.write("shDetail=" + cShDetail + "\n");
            w.write("shDist=" + cShDist + "\n");
            w.write("shCasc=" + cShCasc + "\n");
            w.write("shTrans=" + cShTrans + "\n");
            w.write("sun=" + cSun + "\n");
            w.write("aa=" + cAA + "\n");
            w.write("sharpen=" + cSharpen + "\n");
            w.write("fps=" + cFps + "\n");
            w.write("view=" + cView + "\n");
            w.write("foliage=" + cFoliage + "\n");
            w.write("grass=" + cGrass + "\n");
            w.write("af=" + cAF + "\n");
            w.write("ssr=" + cSSR + "\n");
            w.write("fx=" + cFx + "\n");
            w.write("nq=" + cNQ + "\n");
            w.write("light=" + cLight + "\n");
            w.write("npc=" + cNpc + "\n");
            w.write("clouds=" + cClouds + "\n");
            w.write("bright=" + cBright + "\n");
            w.write("sat=" + cSat + "\n");
            w.write("cont=" + cCont + "\n");
            w.write("ballR=" + sBallRight + "\n");
            w.write("ballT=" + sBallTop + "\n");
            w.write("panL=" + sPanLeft + "\n");
            w.write("panT=" + sPanTop + "\n");
            w.write("panW=" + sPanW + "\n");
            w.write("panH=" + sPanH + "\n");
            w.close();
        } catch (Throwable t) {
        }
    }

    static void writeCfg() {
        String now;
        try {
            now = buildCvars();
            FileWriter w = new FileWriter(CFG);
            w.write(now);
            w.close();
        } catch (Throwable t) {
            return;
        }
        applyDiff(now);
    }

    // 与上次应用的内容做 diff：有变化的 cvar 立刻通过 native console 直调生效
    static void applyDiff(String now) {
        try {
            if (sLastCfg == null) {
                sLastCfg = now;
                return;   // 启动时交给 Lua 初始化路径
            }
            if (now.equals(sLastCfg)) return;
            HashMap<String, String> old = new HashMap<String, String>();
            for (String line : sLastCfg.split("\n")) {
                int p = line.indexOf('=');
                if (p > 0) old.put(line.substring(0, p), line.substring(p + 1));
            }
            for (String line : now.split("\n")) {
                int p = line.indexOf('=');
                if (p <= 0) continue;
                String k = line.substring(0, p);
                String v = line.substring(p + 1);
                if (k.equals("sun_csm") || k.equals("npc_lvl")) continue;
                String ov = old.get(k);
                if (ov == null || !ov.equals(v)) {
                    try {
                        nativeExecConsole(sAct, k + " " + v);
                    } catch (Throwable t) {
                    }
                }
            }
            sLastCfg = now;
        } catch (Throwable t) {
        }
    }

    // ------------------------------------------------------------
    static void add(StringBuilder sb, String k, String v) {
        sb.append(k).append('=').append(v).append('\n');
    }

    static void add(StringBuilder sb, String k, int v) {
        sb.append(k).append('=').append(v).append('\n');
    }

    static String buildCvars() {
        if (cEnabled == 0) return "sun_csm=0\nnpc_lvl=0\n";
        StringBuilder sb = new StringBuilder(6144);

        // ---- 旗舰画质解锁 ----
        if (cFlag == 1) {
            add(sb, "sg.ViewDistanceQuality", 3);
            add(sb, "sg.ShadowQuality", 3);
            add(sb, "sg.PostProcessQuality", 3);
            add(sb, "sg.TextureQuality", 3);
            add(sb, "sg.EffectsQuality", 3);
            add(sb, "sg.FoliageQuality", 3);
            add(sb, "sg.GlobalIlluminationQuality", 3);
            add(sb, "sg.ShadingQuality", 3);
            add(sb, "sg.ReflectionQuality", 3);
            add(sb, "sg.AntiAliasingQuality", 4);
            add(sb, "r.DetailMode", 3);
            add(sb, "r.LightDetailMode", 3);
            add(sb, "r.MaterialQualityLevel", 1);
            add(sb, "r.ProbeGI.DistanceScale", "1.0");
            add(sb, "r.VolumetricFog", 1);
            add(sb, "fx.Niagara.AllowAllDeviceProfiles", 1);
            add(sb, "fx.NiagaraAllowGPUParticles", 1);
            add(sb, "FX.AllowGPUParticles", 1);
            add(sb, "fx.NiagaraAllowComputeShaders", 1);
            add(sb, "fx.Niagara.QualityLevel.Max", 3);
            add(sb, "fx.NiagaraGlobalSystemCountScale", "1.0");
            add(sb, "r.Mobile.SeparateTranslucencyScreenPercentage", 100);
            add(sb, "r.SeparateTranslucency", 1);
            add(sb, "r.RefractionQuality", 2);
            add(sb, "r.TranslucentLightingVolume", 1);
            add(sb, "r.ParticleLODBias", 0);
        }

        // ---- 渲染缩放 ----
        float scale = (50 + cRender * 5) / 100.0f;
        add(sb, "Android.3DSceneMaxDesiredPixelCount", 0);
        add(sb, "r.Mobile.DesiredResX", 0);
        add(sb, "r.Mobile.DesiredResY", 0);
        add(sb, "r.MobileContentScaleFactor", String.format(Locale.US, "%.2f", scale));
        add(sb, "r.ScreenPercentage.MaxResolution", "8192");
        int spct = Math.round((float)Math.sqrt((double) scale) * 100.0f);
        add(sb, "r.ScreenPercentage", String.valueOf(spct));
        add(sb, "r.SecondaryScreenPercentage.GameViewport", 100);
        add(sb, "r.DynamicRes.OperationMode", 0);
        add(sb, "r.DynamicRes.MinScreenPercentage", String.valueOf(spct));
        add(sb, "r.DynamicRes.MaxScreenPercentage", String.valueOf(spct));

        // ---- 贴图分辨率 ----
        String[] pool = {"1024", "1536", "2048", "3072", "4096"};
        String[] mipBias = {"2", "1", "0", "0", "0"};
        String[] useMips = {"0", "0", "0", "0", "1"};
        add(sb, "r.Streaming.PoolSize", pool[cTex]);
        add(sb, "r.Streaming.MipBias", mipBias[cTex]);
        add(sb, "r.MipMapLODBias", "-1.0");
        add(sb, "r.Streaming.UseAllMips", useMips[cTex]);
        add(sb, "r.Streaming.FullyLoadUsedTextures", 0);
        add(sb, "r.Streaming.Boost", "2.0");
        add(sb, "r.Streaming.LimitPoolSizeToVRAM", 0);

        // ---- 阴影分辨率（5 档：1024..16384）----
        int[] shResArr = {1024, 2048, 4096, 8128, 16384};
        int shResVal = shResArr[cShRes];
        add(sb, "r.Shadow.MaxResolution", shResVal);
        add(sb, "r.Shadow.MaxCSMResolution", shResVal);
        add(sb, "r.Mobile.Shadow.AtlasedResolution", shResVal);
        add(sb, "r.Shadow.MaxDistantShadowResolution", 4096);
        add(sb, "r.Shadow.AlwaysAllocateMaxResolutionAtlases", 1);
        add(sb, "r.Shadow.MaxNumFarShadowCascades", 10);
        add(sb, "r.Shadow.CSMTileCaching.Mobile.Enable", 0);
        add(sb, "r.Shadow.CSMTileCaching.Enable", 0);

        // ---- 阴影细节（0..4）----
        String[][] sh = {
                {"2", "1", "1.0", "0.03", "0.02", "0.01", "500", "500", "0.01", "3000", "50", "800", "1.0", "32", "16", "1600", "800"},
                {"1", "1", "0.65", "0.015", "0.01", "0.005", "1500", "2000", "0.005", "6000", "150", "2000", "1.5", "24", "12", "3000", "1500"},
                {"0", "0", "0.4", "0.005", "0.003", "0.002", "5000", "6000", "0.002", "10000", "300", "4000", "2.0", "16", "8", "6000", "3000"},
                {"0", "0", "0.25", "0.001", "0.0005", "0.0005", "15000", "15000", "0.0005", "20000", "600", "8000", "2.5", "8", "4", "12000", "6000"},
                {"0", "0", "0.15", "0.0001", "0.0001", "0.0001", "50000", "-1", "0.0", "50000", "1000", "20000", "3.0", "4", "1", "25000", "10000"}
        };
        String[] d = sh[cShDetail];
        add(sb, "r.Shadow.StaticMeshLODBias", d[0]);
        add(sb, "r.Shadow.FarShadowStaticMeshLODBias", d[1]);
        add(sb, "r.Shadow.LODDistanceFactor", d[2]);
        add(sb, "r.Shadow.LODDistanceFactor.CascadeScale", d[2]);
        add(sb, "r.Shadow.FarShadow.LODDistanceFactor", d[2]);
        add(sb, "r.Shadow.RadiusThreshold", d[3]);
        add(sb, "r.Shadow.RadiusThresholdFar", d[4]);
        add(sb, "r.MinScreenRadiusForCSMDepth", d[5]);
        add(sb, "r.Shadow.MinScreenSize", d[5]);
        add(sb, "r.MinScreenSizeCullingDistance", d[6]);
        add(sb, "r.Shadow.PerObjectDistanceCull", d[7]);
        add(sb, "r.Shadow.PerObjectScreenSizeCull", d[8]);
        add(sb, "r.EnableDefaultLightShadowCullingDistance", d[9]);
        add(sb, "r.Shadow.CSMCascadeFadeDistance", d[10]);
        add(sb, "r.Shadow.CSMTileCaching.ReceiverFadeDistance", d[11]);
        add(sb, "r.Shadow.TexelsPerPixel", d[12]);
        add(sb, "r.Shadow.MinResolution", d[13]);
        add(sb, "r.Shadow.FadeResolution", d[14]);
        add(sb, "r.Shadow.MinPreShadowResolution", d[13]);
        add(sb, "r.Shadow.PreShadowFadeResolution", d[14]);
        add(sb, "r.Shadow.WholeSceneShadowProjection.HalfRes", cShDetail >= 2 ? "0" : "1");
        add(sb, "r.Shadow.PerObjectShadowProjection.HalfRes", cShDetail >= 2 ? "0" : "1");
        add(sb, "r.Shadow.CSMShadowDistanceFadeoutMultiplier", "1.0");
        add(sb, "r.ContactShadows", cShDetail >= 2 ? "1" : "0");
        add(sb, "r.ContactShadows.Intensity.FadeStart", d[15]);
        add(sb, "r.ContactShadows.Intensity.FadeLength", d[16]);

        // ---- 阴影距离 / 级联数 / 级联扩散 ----
        add(sb, "r.Shadow.DistanceScale", String.format(Locale.US, "%.2f", 0.5f + cShDist * 0.25f));
        add(sb, "r.Shadow.CSM.MaxCascades", cShCasc + 1);
        add(sb, "r.Shadow.CSM.TransitionScale", String.format(Locale.US, "%.2f", 0.5f + cShTrans * 0.25f));

        // ---- 抗锯齿 / 锐化 ----
        int[] aaIds = {0, 1, 2, 4};
        add(sb, "r.AntiAliasingMethod", aaIds[cAA]);
        add(sb, "r.Tonemapper.Sharpen", String.format(Locale.US, "%.2f", cSharpen * 0.1f));

        // ---- 世界视距 ----
        float view = 0.5f + cView * 0.25f;
        add(sb, "r.ViewDistanceScale", String.format(Locale.US, "%.2f", view));
        add(sb, "r.ViewDistanceScale.SecondaryScale", String.format(Locale.US, "%.2f", view));
        add(sb, "r.ViewDistanceScale.ApplySecondaryScale", 1);
        add(sb, "r.StaticMesh.CullDistanceScaleMobile", String.format(Locale.US, "%.2f", view * 1.25f));
        add(sb, "r.InstancedStaticMeshes.CullDistanceScaleMobile", String.format(Locale.US, "%.2f", view * 1.25f));
        add(sb, "wp.Runtime.SpatialHashLoadingRangeScale", String.format(Locale.US, "%.2f", view * 0.7f));
        double lod = 1.0 / Math.max(view, 0.1);
        if (lod > 1.0) lod = 1.0;
        if (lod < 0.15) lod = 0.15;
        add(sb, "r.StaticMeshLODDistanceScale", String.format(Locale.US, "%.2f", lod));

        // ---- 植被 / 草地 ----
        float fol = 0.5f + cFoliage * 0.25f;
        add(sb, "foliage.CullDistanceScale", String.format(Locale.US, "%.2f", fol));
        add(sb, "foliage.LODDistanceScale", String.format(Locale.US, "%.2f", fol));
        add(sb, "foliage.MinLOD", 0);
        add(sb, "foliage.ForceLOD", -1);
        float grass = 0.2f + cGrass * 0.1f;
        add(sb, "grass.CullDistanceScale", "0.50");
        add(sb, "grass.densityScale", String.format(Locale.US, "%.2f", grass));
        add(sb, "foliage.DensityScale", String.format(Locale.US, "%.2f", grass));
        add(sb, "grass.MaxCreatePerFrame", 64);
        add(sb, "grass.DisableDynamicShadows", 0);

        // ---- AF ----
        int[] afArr = {1, 4, 8, 16};
        add(sb, "r.MaxAnisotropy", afArr[cAF]);

        // ---- SSR ----
        if (cSSR == 0) {
            add(sb, "r.SSR.Quality", 0);
            add(sb, "r.Water.SingleLayer.Reflection", 2);
            add(sb, "r.Water.SingleLayer.SSRTAA", 0);
        } else {
            add(sb, "r.ReflectionMethod", 2);
            add(sb, "r.SSR.Quality", cSSR);
            add(sb, "r.SSR.HalfResSceneColor", cSSR >= 4 ? "0" : "1");
            add(sb, "r.SSR.MaxRoughness", cSSR >= 4 ? "0.95" : "0.9");
            add(sb, "r.SSR.Temporal", 1);
            add(sb, "r.Water.SingleLayer.Reflection", 3);
            add(sb, "r.Water.SingleLayer.SSRTAA", 1);
            add(sb, "r.Water.SingleLayer.Reflection.ScreenTraces", 1);
            add(sb, "r.Mobile.PlanarReflectionMode", 0);
            if (cSSR >= 4) {
                add(sb, "r.ReflectionCaptureResolution", "512");
                add(sb, "r.ReflectionCapture.MobilePrioritizeByView", 1);
            }
        }

        // ---- 粒子与特效 ----
        String[] fxSpawn = {"1.0", "1.5", "2.0", "3.0"};
        String[] fxCpuMax = {"250000", "500000", "1000000", "2000000"};
        String[] fxCpuPer = {"10000", "100000", "250000", "500000"};
        String[] fxGpuSpawn = {"500000", "1000000", "2000000", "4000000"};
        String[] fxGpuPer = {"500000", "1048576", "2000000", "4000000"};
        String[] fxTile = {"100", "512", "1024", "2048"};
        String[] fxPool = {"2097152", "4194304", "8388608", "16777216"};
        add(sb, "sg.EffectsQuality", cFx);
        add(sb, "r.EmitterSpawnRateScale", fxSpawn[cFx]);
        add(sb, "r.ParticleLODBias", 0);
        add(sb, "r.SeparateTranslucency", 1);
        add(sb, "r.RefractionQuality", 2);
        add(sb, "r.TranslucentLightingVolume", 1);
        add(sb, "fx.MaxNiagaraCPUParticlesPerEmitter", fxCpuMax[cFx]);
        add(sb, "FX.MaxCPUParticlesPerEmitter", fxCpuPer[cFx]);
        add(sb, "fx.MaxNiagaraGPUParticlesSpawnPerFrame", fxGpuSpawn[cFx]);
        add(sb, "FX.MaxGPUParticlesSpawnedPerFrame", fxGpuPer[cFx]);
        add(sb, "FX.MaxParticleTilePreAllocation", fxTile[cFx]);
        add(sb, "r.Emitter.FastPoolMaxFreeSize", fxPool[cFx]);
        add(sb, "fx.EnableNiagaraLightRendering", 1);
        add(sb, "fx.EnableNiagaraSpriteRendering", 1);
        add(sb, "fx.EnableNiagaraMeshRendering", 1);
        add(sb, "fx.EnableNiagaraRibbonRendering", 1);
        if (cNQ <= 0) {
            add(sb, "fx.Niagara.QualityLevel", Math.min(cFx, 1));
        } else {
            add(sb, "fx.Niagara.QualityLevel", cl(cNQ - 1, 0, 1));
        }

        // ---- 灯光与辉光 ----
        String[] lightDist = {"3000", "8000", "20000", "50000"};
        add(sb, "r.BloomQuality", new int[]{3, 4, 5, 5}[cLight]);
        add(sb, "r.LightMaxDrawDistanceScale", new String[]{"1.0", "2.5", "5.0", "10.0"}[cLight]);
        add(sb, "r.EnableDefaultLightCullingDistance", lightDist[cLight]);
        add(sb, "r.SimpleLightsCullingDistance", lightDist[cLight]);
        add(sb, "r.MinScreenRadiusForLights", new String[]{"0.03", "0.015", "0.005", "0.0005"}[cLight]);
        add(sb, "r.ParticleLightQuality", new int[]{1, 1, 2, 2}[cLight]);
        add(sb, "r.LightShaftQuality", new int[]{0, 1, 1, 1}[cLight]);
        add(sb, "r.LightFunctionQuality", new int[]{1, 1, 2, 2}[cLight]);
        add(sb, "r.LensFlareQuality", new int[]{1, 2, 2, 3}[cLight]);
        add(sb, "r.EyeAdaptationQuality", new int[]{2, 2, 3, 3}[cLight]);
        add(sb, "r.LightCulling.Quality", 1);

        // ---- NPC 与车流距离 ----
        int[] npcBudget = {1, 1, 0, 0};
        add(sb, "r.ViewDistanceScale.SkeletalMeshOverlay", new String[]{"1.0", "2.5", "5.0", "10.0"}[cNpc]);
        add(sb, "r.SkeletalMeshLODRadiusScale", new String[]{"0.75", "1.0", "1.0", "1.5"}[cNpc]);
        add(sb, "r.SkeletalMesh.MinLodQualityLevel", 0);
        add(sb, "r.SkeletalMesh.SkipLODSettingsScreenSize", new String[]{"0.02", "0.008", "0.002", "0.0001"}[cNpc]);
        add(sb, "r.SkeletalMeshLODBias", new int[]{0, 0, -1, -2}[cNpc]);
        add(sb, "a.URO.Enable", npcBudget[cNpc]);
        add(sb, "a.Budget.Enabled", npcBudget[cNpc]);
        add(sb, "a.Budget.MinQuality", new String[]{"0.25", "0.5", "0.9", "1.0"}[cNpc]);
        add(sb, "a.Budget.SignificanceThrottle.Enabled", npcBudget[cNpc]);
        add(sb, "SM.EnableActorSignificance", npcBudget[cNpc]);
        add(sb, "a.Budget.AutoCalculatedSignificanceMaxDistance",
                new String[]{"20000", "80000", "200000", "500000"}[cNpc]);
        add(sb, "a.Budget.MaxTickRate", new int[]{10, 20, 40, 60}[cNpc]);
        add(sb, "a.Budget.MaxInterpolatedComponents", new int[]{16, 64, 128, 256}[cNpc]);
        add(sb, "a.Budget.MaxTickedOffsreen", new int[]{4, 16, 32, 64}[cNpc]);

        // ---- 体积云 ----
        add(sb, "r.VolumetricCloud", cClouds);

        // ---- 色彩 ----
        add(sb, "r.Color.OutputGain", String.format(Locale.US, "%.4f", cBright / 100.0f * 0.8f + 0.6f));
        float sat2;
        float sat3;
        if (cSat <= 50) {
            sat2 = (cSat / 50.0f) * 0.35f;
            sat3 = 0.65f;
        } else {
            sat2 = ((cSat - 50) / 50.0f) * 0.25f;
            sat3 = 1.0f;
        }
        add(sb, "r.Color.OutputSaturation", String.format(Locale.US, "%.4f", sat2 + sat3));
        add(sb, "r.Color.OutputContrast", String.format(Locale.US, "%.4f", cCont / 100.0f * 0.6f + 0.7f));

        // ---- 控制项（Lua 读取，不是 CVar）----
        add(sb, "sun_csm", cSun);
        add(sb, "npc_lvl", cNpc > 0 ? (4 - cNpc) : 0);

        // ---- 帧率 ----
        add(sb, "t.MaxFPS", 20 + cFps * 5);

        return sb.toString();
    }

    static boolean exportToDownloads(Activity a, String content) {
        try {
            android.content.ContentResolver cr = a.getContentResolver();
            try {
                android.database.Cursor c = cr.query(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{"_id"}, "_display_name='spc_export.cfg'", null, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        cr.delete(android.content.ContentUris.withAppendedId(
                                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                c.getLong(0)), null, null);
                    }
                    c.close();
                }
            } catch (Throwable t) {
            }
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "spc_export.cfg");
            cv.put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
            cv.put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
            android.net.Uri uri = cr.insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return false;
            java.io.OutputStream os = cr.openOutputStream(uri);
            os.write(content.getBytes("UTF-8"));
            os.close();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // native 侧 onActivityResult 钩子回调（SAF 选完保存位置后）
    public static void onExportPicked(final String uriStr) {
        final Activity a = sAct;
        if (a == null || uriStr == null) return;
        a.runOnUiThread(new Runnable() {
            public void run() {
                try {
                    android.net.Uri u = android.net.Uri.parse(uriStr);
                    java.io.OutputStream os = a.getContentResolver().openOutputStream(u, "wt");
                    os.write(stateText().getBytes("UTF-8"));
                    os.close();
                    Toast.makeText(a, "已导出配置", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(a, "导出失败", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    // native 侧 onActivityResult 钩子回调（SAF 选完文件后）
    public static void onImportPicked(final String uriStr) {
        final Activity a = sAct;
        if (a == null || uriStr == null) return;
        a.runOnUiThread(new Runnable() {
            public void run() {
                readAndImport(a, "uri:" + uriStr);
            }
        });
    }

    static void readAndImport(Activity a, String src) {
        try {
            String txt = null;
            if (src.startsWith("uri:")) {
                java.io.InputStream in = a.getContentResolver().openInputStream(
                        android.net.Uri.parse(src.substring(4)));
                BufferedReader br = new BufferedReader(
                        new java.io.InputStreamReader(in, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();
                txt = sb.toString();
            } else if (src.startsWith("path:")) {
                BufferedReader br = new BufferedReader(new FileReader(src.substring(5)));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();
                txt = sb.toString();
            }
            if (txt != null && applyStateText(txt)) {
                clampStates();
                syncBars();
                writeState();
                writeCfg();
                Toast.makeText(a, "已导入配置", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(a, "配置文件无效", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Toast.makeText(a, "导入失败", Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------
    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static GradientDrawable roundBg(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(sAct, radius));
        if (stroke != 0) g.setStroke(dp(sAct, 1.4f), stroke);
        return g;
    }

    interface Fmt {String f(int v);}

    interface Cb {void on(int v);}

    // ------------------------------------------------------------
    static void buildUi(final Activity a) {
        sIdx = 0;
        ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
        if (content == null) return;

        // ---------------- 悬浮球：圆角方块 + “银” ----------------
        sBall = new TextView(a);
        sBall.setText("银");
        sBall.setTextColor(ACCENT);
        sBall.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sBall.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        sBall.setGravity(Gravity.CENTER);
        sBall.setBackground(roundBg(BG_DARK, ACCENT, 12));
        final FrameLayout.LayoutParams ballLp =
                new FrameLayout.LayoutParams(dp(a, 50), dp(a, 50));
        ballLp.gravity = Gravity.TOP | Gravity.RIGHT;
        int dm0w = a.getResources().getDisplayMetrics().widthPixels;
        int dm0h = a.getResources().getDisplayMetrics().heightPixels;
        ballLp.rightMargin = sBallRight >= 0 ? clampI(sBallRight, 0, Math.max(0, dm0w - dp(a, 50))) : dp(a, 14);
        ballLp.topMargin = sBallTop >= 0 ? clampI(sBallTop, 0, Math.max(0, dm0h - dp(a, 50))) : dp(a, 16);
        content.addView(sBall, ballLp);

        // ---------------- 面板：可拖拽；高度放满 ----------------
        final int dmW = a.getResources().getDisplayMetrics().widthPixels;
        final int dmH = a.getResources().getDisplayMetrics().heightPixels;
        int pw0 = Math.min(dp(a, 600), (int) (dmW * 0.92f));
        int ph0 = dmH;
        if (sPanW > 0) pw0 = clampI(sPanW, dp(a, 200), dmW);
        if (sPanH > 0) ph0 = clampI(sPanH, dp(a, 120), dmH);
        final int panelW = pw0;
        final int panelH = ph0;

        final LinearLayout pane = new LinearLayout(a);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackground(roundBg(BG_DARK, ACCENT_DIM, 10));
        int pad = dp(a, 10);
        pane.setPadding(pad, dp(a, 8), pad, dp(a, 8));

        final LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.VERTICAL);

        // 标题
        TextView title = new TextView(a);
        title.setText("银城 · 角色画质 v1.0");
        title.setTextColor(ACCENT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        header.addView(title);

        // 状态行
        sStatusView = new TextView(a);
        sStatusView.setText("状态：等待游戏加载…");
        sStatusView.setTextColor(TXT_SUB);
        sStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f);
        header.addView(sStatusView);
        pane.addView(header);

        final ScrollView sv = new ScrollView(a);
        final LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        sv.addView(panel, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pane.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // 右下角拖拽手柄：自由调节二级面板大小
        TextView grip = new TextView(a);
        grip.setText("◢");
        grip.setGravity(Gravity.END);
        grip.setTextColor(ACCENT_DIM);
        grip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        pane.addView(grip, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 22)));

        final FrameLayout.LayoutParams svlp = new FrameLayout.LayoutParams(panelW, panelH);
        svlp.gravity = Gravity.TOP | Gravity.LEFT;
        svlp.leftMargin = clampI(sPanLeft >= 0 ? sPanLeft : dp(a, 14), 0,
                Math.max(0, dmW - panelW));
        svlp.topMargin = clampI(sPanTop >= 0 ? sPanTop : 0, 0, Math.max(0, dmH - panelH));
        content.addView(pane, svlp);
        pane.setVisibility(View.GONE);
        sPanel = pane;

        // 拖动标题栏移动面板（位置会记住）
        header.setOnTouchListener(new View.OnTouchListener() {
            float dx0, dy0;
            int l0, t0;
            boolean moved;

            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dx0 = e.getRawX();
                        dy0 = e.getRawY();
                        l0 = svlp.leftMargin;
                        t0 = svlp.topMargin;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - dx0;
                        float dy = e.getRawY() - dy0;
                        if (Math.abs(dx) > dp(a, 5) || Math.abs(dy) > dp(a, 5)) moved = true;
                        if (moved) {
                            svlp.leftMargin = clampI(l0 + (int) dx, 0, Math.max(0, dmW - svlp.width));
                            svlp.topMargin = clampI(t0 + (int) dy, 0, Math.max(0, dmH - svlp.height));
                            pane.setLayoutParams(svlp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            sPanLeft = svlp.leftMargin;
                            sPanTop = svlp.topMargin;
                            writeState();
                        }
                        return true;
                }
                return false;
            }
        });

        grip.setOnTouchListener(new View.OnTouchListener() {
            float dx0, dy0;
            int w0, h0, l0, t0;
            boolean moved;

            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dx0 = e.getRawX();
                        dy0 = e.getRawY();
                        w0 = svlp.width;
                        h0 = svlp.height;
                        l0 = svlp.leftMargin;
                        t0 = svlp.topMargin;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - dx0;
                        float dy = e.getRawY() - dy0;
                        if (Math.abs(dx) > dp(a, 4) || Math.abs(dy) > dp(a, 4)) moved = true;
                        if (moved) {
                            int nw = clampI(w0 + (int) dx, dp(a, 200), dmW);
                            int nh = clampI(h0 + (int) dy, dp(a, 120), dmH);
                            if (l0 + nw > dmW) nw = dmW - l0;
                            if (t0 + nh > dmH) nh = dmH - t0;
                            svlp.width = nw;
                            svlp.height = nh;
                            pane.setLayoutParams(svlp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            sPanW = svlp.width;
                            sPanH = svlp.height;
                            sPanLeft = svlp.leftMargin;
                            sPanTop = svlp.topMargin;
                            writeState();
                        }
                        return true;
                }
                return false;
            }
        });

        // 预设档位（折叠，防误触）
        final TextView presetToggle = new TextView(a);
        presetToggle.setText("预设档位 ▸");
        presetToggle.setTextColor(ACCENT);
        presetToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        presetToggle.setPadding(0, dp(a, 6), 0, dp(a, 6));
        panel.addView(presetToggle);

        final LinearLayout prow = new LinearLayout(a);
        prow.setOrientation(LinearLayout.HORIZONTAL);
        prow.setPadding(0, dp(a, 2), 0, dp(a, 2));
        Button bLow = new Button(a);
        bLow.setText("低功耗");
        Button bMax = new Button(a);
        bMax.setText("角色极致");
        Button bEco = new Button(a);
        bEco.setText("省电");
        Button[] btns = {bLow, bMax, bEco};
        for (int i2 = 0; i2 < btns.length; i2++) {
            btns[i2].setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            btns[i2].setTextColor(ACCENT);
            btns[i2].setBackgroundTintList(ColorStateList.valueOf(0xFF2C2416));
            btns[i2].setMinHeight(0);
            btns[i2].setMinimumHeight(0);
            btns[i2].setMinWidth(0);
            btns[i2].setMinimumWidth(0);
            btns[i2].setPadding(dp(a, 6), dp(a, 1), dp(a, 6), dp(a, 1));
            btns[i2].setIncludeFontPadding(false);
            prow.addView(btns[i2], new LinearLayout.LayoutParams(0, dp(a, 26), 1f));
        }
        prow.setVisibility(View.GONE);
        panel.addView(prow);

        presetToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (prow.getVisibility() == View.VISIBLE) {
                    prow.setVisibility(View.GONE);
                    presetToggle.setText("预设档位 ▸");
                } else {
                    prow.setVisibility(View.VISIBLE);
                    presetToggle.setText("预设档位 ▾");
                }
            }
        });

        // 配置操作（折叠 + 小按钮）
        final TextView actionToggle = new TextView(a);
        actionToggle.setText("配置操作 ▸");
        actionToggle.setTextColor(ACCENT);
        actionToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        actionToggle.setPadding(0, dp(a, 6), 0, dp(a, 6));
        panel.addView(actionToggle);

        final LinearLayout xrow = new LinearLayout(a);
        xrow.setOrientation(LinearLayout.HORIZONTAL);
        Button bReset = new Button(a);
        bReset.setText("恢复原版");
        Button bExport = new Button(a);
        bExport.setText("导出配置");
        Button bImport = new Button(a);
        bImport.setText("导入配置");
        Button[] xbtns = {bReset, bExport, bImport};
        for (int i2 = 0; i2 < xbtns.length; i2++) {
            xbtns[i2].setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            xbtns[i2].setTextColor(ACCENT);
            xbtns[i2].setBackgroundTintList(ColorStateList.valueOf(0xFF2C2416));
            xbtns[i2].setMinHeight(0);
            xbtns[i2].setMinimumHeight(0);
            xbtns[i2].setMinWidth(0);
            xbtns[i2].setMinimumWidth(0);
            xbtns[i2].setPadding(dp(a, 6), dp(a, 1), dp(a, 6), dp(a, 1));
            xbtns[i2].setIncludeFontPadding(false);
            xrow.addView(xbtns[i2], new LinearLayout.LayoutParams(0, dp(a, 26), 1f));
        }
        xrow.setVisibility(View.GONE);
        panel.addView(xrow);

        actionToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (xrow.getVisibility() == View.VISIBLE) {
                    xrow.setVisibility(View.GONE);
                    actionToggle.setText("配置操作 ▸");
                } else {
                    xrow.setVisibility(View.VISIBLE);
                    actionToggle.setText("配置操作 ▾");
                }
            }
        });

        // ---------------- 滑块 ----------------
        final String[] yn = {"关", "开"};
        final String[] texNames = {"低", "中", "高", "超高", "极致"};
        final String[] shDetailNames = {"低", "中", "高", "超高", "极致"};
        final String[] shResNames = {"1024", "2048", "4096", "8128", "16384"};
        final String[] aaNames = {"关闭", "FXAA", "TAA", "TSR"};
        final String[] afNames = {"1x", "4x", "8x", "16x"};
        final String[] nqNames = {"自动", "低", "中"};
        final String[] lvl4 = {"标准", "高", "超高", "极致"};
        final String[] cloudNames = {"关", "开"};

        addSlider(a, panel, "旗舰画质解锁", 1, cFlag, new Fmt() {
            public String f(int v) { return yn[v]; }
        }, new Cb() {
            public void on(int v) { cFlag = v; }
        });
        addSlider(a, panel, "渲染倍率", 30, cRender, new Fmt() {
            public String f(int v) { return (50 + v * 5) + "%"; }
        }, new Cb() {
            public void on(int v) { cRender = v; }
        });
        addSlider(a, panel, "贴图清晰度", 4, cTex, new Fmt() {
            public String f(int v) { return texNames[v]; }
        }, new Cb() {
            public void on(int v) { cTex = v; }
        });
        addSlider(a, panel, "阴影贴图分辨率", 4, cShRes, new Fmt() {
            public String f(int v) { return shResNames[v]; }
        }, new Cb() {
            public void on(int v) { cShRes = v; }
        });
        addSlider(a, panel, "阴影细节等级", 4, cShDetail, new Fmt() {
            public String f(int v) { return shDetailNames[v]; }
        }, new Cb() {
            public void on(int v) { cShDetail = v; }
        });
        addSlider(a, panel, "阴影可视距离", 14, cShDist, new Fmt() {
            public String f(int v) { return String.format(Locale.US, "%.2fx", 0.5f + v * 0.25f); }
        }, new Cb() {
            public void on(int v) { cShDist = v; }
        });
        addSlider(a, panel, "阴影级联层数", 5, cShCasc, new Fmt() {
            public String f(int v) { return (v + 1) + " 层"; }
        }, new Cb() {
            public void on(int v) { cShCasc = v; }
        });
        addSlider(a, panel, "级联过渡宽度", 14, cShTrans, new Fmt() {
            public String f(int v) { return String.format(Locale.US, "%.2fx", 0.5f + v * 0.25f); }
        }, new Cb() {
            public void on(int v) { cShTrans = v; }
        });
        final String[] sunNames = {"关闭", "150 米/4 级", "300 米/6 级"};
        addSlider(a, panel, "太阳阴影级联", 2, cSun, new Fmt() {
            public String f(int v) { return sunNames[v]; }
        }, new Cb() {
            public void on(int v) { cSun = v; }
        });
        addSlider(a, panel, "抗锯齿方式", 3, cAA, new Fmt() {
            public String f(int v) { return aaNames[v]; }
        }, new Cb() {
            public void on(int v) { cAA = v; }
        });
        addSlider(a, panel, "画面锐化", 30, cSharpen, new Fmt() {
            public String f(int v) { return String.format(Locale.US, "%.1f", v * 0.1f); }
        }, new Cb() {
            public void on(int v) { cSharpen = v; }
        });
        addSlider(a, panel, "帧率上限", 25, cFps, new Fmt() {
            public String f(int v) { return (20 + v * 5) + "帧"; }
        }, new Cb() {
            public void on(int v) { cFps = v; }
        });
        addSlider(a, panel, "场景可视距离", 38, cView, new Fmt() {
            public String f(int v) { return String.format(Locale.US, "%.2fx", 0.5f + v * 0.25f); }
        }, new Cb() {
            public void on(int v) { cView = v; }
        });
        addSlider(a, panel, "植被可视距离", 38, cFoliage, new Fmt() {
            public String f(int v) { return String.format(Locale.US, "%.2fx", 0.5f + v * 0.25f); }
        }, new Cb() {
            public void on(int v) { cFoliage = v; }
        });
        addSlider(a, panel, "草地密度", 48, cGrass, new Fmt() {
            public String f(int v) { return String.format(Locale.US, "%.1fx", 0.2f + v * 0.1f); }
        }, new Cb() {
            public void on(int v) { cGrass = v; }
        });
        addSlider(a, panel, "纹理各向异性过滤", 3, cAF, new Fmt() {
            public String f(int v) { return afNames[v]; }
        }, new Cb() {
            public void on(int v) { cAF = v; }
        });
        addSlider(a, panel, "屏幕空间反射", 4, cSSR, new Fmt() {
            public String f(int v) { return v == 0 ? "关闭" : (v + " 级"); }
        }, new Cb() {
            public void on(int v) { cSSR = v; }
        });
        addSlider(a, panel, "粒子特效等级", 3, cFx, new Fmt() {
            public String f(int v) { return lvl4[v]; }
        }, new Cb() {
            public void on(int v) { cFx = v; }
        });
        addSlider(a, panel, "Niagara 特效质量", 2, cNQ, new Fmt() {
            public String f(int v) { return nqNames[v]; }
        }, new Cb() {
            public void on(int v) { cNQ = v; }
        });
        addSlider(a, panel, "灯光与泛光", 3, cLight, new Fmt() {
            public String f(int v) { return lvl4[v]; }
        }, new Cb() {
            public void on(int v) { cLight = v; }
        });
        addSlider(a, panel, "NPC/车流距离", 3, cNpc, new Fmt() {
            public String f(int v) { return lvl4[v]; }
        }, new Cb() {
            public void on(int v) { cNpc = v; }
        });
        addSlider(a, panel, "体积云", 1, cClouds, new Fmt() {
            public String f(int v) { return cloudNames[v]; }
        }, new Cb() {
            public void on(int v) { cClouds = v; }
        });
        addSlider(a, panel, "亮度", 100, cBright, new Fmt() {
            public String f(int v) { return String.valueOf(v); }
        }, new Cb() {
            public void on(int v) { cBright = v; }
        });
        addSlider(a, panel, "饱和度", 100, cSat, new Fmt() {
            public String f(int v) { return String.valueOf(v); }
        }, new Cb() {
            public void on(int v) { cSat = v; }
        });
        addSlider(a, panel, "对比度", 100, cCont, new Fmt() {
            public String f(int v) { return String.valueOf(v); }
        }, new Cb() {
            public void on(int v) { cCont = v; }
        });

        TextView tip = new TextView(a);
        tip.setText("长按悬浮球可隐藏悬浮窗（重进游戏恢复）");
        tip.setTextColor(TXT_TIP);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7.5f);
        tip.setPadding(0, dp(a, 4), 0, 0);
        panel.addView(tip);

        bLow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cEnabled = 1; cFlag = 1; cRender = 20; cTex = 4; cShRes = 1; cShDetail = 3;
                cShDist = 2; cShCasc = 1; cShTrans = 2; cSun = 0; cAA = 3; cSharpen = 12; cFps = 8;
                cView = 4; cFoliage = 0; cGrass = 0; cAF = 2; cSSR = 0; cFx = 1; cNQ = 0;
                cLight = 2; cNpc = 0; cClouds = 0; cBright = 25; cSat = 70; cCont = 70;
                syncBars(); writeState(); writeCfg();
                Toast.makeText(a, "已切换：人物·低功耗", Toast.LENGTH_SHORT).show();
            }
        });
        bMax.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cEnabled = 1; cFlag = 1; cRender = 30; cTex = 4; cShRes = 2; cShDetail = 4;
                cShDist = 6; cShCasc = 3; cShTrans = 4; cSun = 1; cAA = 3; cSharpen = 12; cFps = 20;
                cView = 8; cFoliage = 2; cGrass = 0; cAF = 3; cSSR = 2; cFx = 3; cNQ = 0;
                cLight = 3; cNpc = 3; cClouds = 0; cBright = 25; cSat = 70; cCont = 70;
                syncBars(); writeState(); writeCfg();
                Toast.makeText(a, "已切换：角色·极致", Toast.LENGTH_SHORT).show();
            }
        });
        bEco.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cEnabled = 1; cFlag = 1; cRender = 10; cTex = 3; cShRes = 0; cShDetail = 2;
                cShDist = 1; cShCasc = 0; cShTrans = 1; cSun = 0; cAA = 3; cSharpen = 8; cFps = 5;
                cView = 0; cFoliage = 0; cGrass = 0; cAF = 1; cSSR = 0; cFx = 0; cNQ = 0;
                cLight = 1; cNpc = 0; cClouds = 0; cBright = 25; cSat = 70; cCont = 70;
                syncBars(); writeState(); writeCfg();
                Toast.makeText(a, "已切换：省电", Toast.LENGTH_SHORT).show();
            }
        });

        bReset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                new android.app.AlertDialog.Builder(a)
                    .setTitle("恢复原版？")
                    .setMessage("模块将不再生效，重进游戏后参数回到游戏原版。")
                    .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) {
                            cEnabled = 0;
                            writeState();
                            writeCfg();
                            Toast.makeText(a, "已恢复原版（重进游戏生效）", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            }
        });
        bExport.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    android.content.Intent it = new android.content.Intent(
                            android.content.Intent.ACTION_CREATE_DOCUMENT);
                    it.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                    it.setType("text/plain");
                    it.putExtra(android.content.Intent.EXTRA_TITLE, "spc_export.cfg");
                    sAct.startActivityForResult(it, 0x5351);
                } catch (Throwable t) {
                    Toast.makeText(a, "打不开系统文件选择器", Toast.LENGTH_SHORT).show();
                }
            }
        });
        bImport.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    android.content.Intent it = new android.content.Intent(
                            android.content.Intent.ACTION_OPEN_DOCUMENT);
                    it.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                    it.setType("*/*");
                    sAct.startActivityForResult(it, 0x5350);
                } catch (Throwable t) {
                    Toast.makeText(a, "打不开系统文件选择器", Toast.LENGTH_SHORT).show();
                }
            }
        });

        sBall.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startRight, startTop;
            long downTime;
            boolean moved;

            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        downTime = System.currentTimeMillis();
                        moved = false;
                        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sBall.getLayoutParams();
                        startRight = lp.rightMargin;
                        startTop = lp.topMargin;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downRawX;
                        float dy = e.getRawY() - downRawY;
                        if (Math.abs(dx) > dp(a, 8) || Math.abs(dy) > dp(a, 8)) moved = true;
                        if (moved) {
                            FrameLayout.LayoutParams lp2 = (FrameLayout.LayoutParams) sBall.getLayoutParams();
                            lp2.rightMargin = Math.max(0, startRight - (int) dx);
                            lp2.topMargin = Math.max(0, startTop + (int) dy);
                            sBall.setLayoutParams(lp2);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        if (moved) {
                            FrameLayout.LayoutParams lpEnd = (FrameLayout.LayoutParams) sBall.getLayoutParams();
                            sBallRight = lpEnd.rightMargin;
                            sBallTop = lpEnd.topMargin;
                            writeState();
                        }
                        if (!moved) {
                            long dur = System.currentTimeMillis() - downTime;
                            if (dur >= 450) {
                                sBall.setVisibility(View.GONE);
                                if (sPanel != null) sPanel.setVisibility(View.GONE);
                                Toast.makeText(a, "悬浮窗已隐藏，重进游戏可恢复", Toast.LENGTH_SHORT).show();
                            } else {
                                if (sPanel != null) {
                                    int vis = sPanel.getVisibility();
                                    sPanel.setVisibility(vis == View.VISIBLE ? View.GONE : View.VISIBLE);
                                }
                                sBall.bringToFront();
                            }
                        }
                        return true;
                    }
                }
                return false;
            }
        });
        sBall.bringToFront();
    }

    static int sIdx = 0;

    static void addSlider(Context c, LinearLayout parent, String label, int max, int cur,
                          final Fmt fmt, final Cb cb) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextColor(TXT_SUB);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
        row.addView(tv, new LinearLayout.LayoutParams(dp(c, 112),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        final SeekBar sb = new SeekBar(c);
        sb.setMax(max);
        sb.setProgress(cur);
        try {
            sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
            sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        } catch (Throwable t) {
        }
        row.addView(sb, new LinearLayout.LayoutParams(0, dp(c, 42), 1f));

        final TextView vv = new TextView(c);
        vv.setTextColor(TXT_MAIN);
        vv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
        vv.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        vv.setText(fmt.f(cur));
        row.addView(vv, new LinearLayout.LayoutParams(dp(c, 62),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                vv.setText(fmt.f(v));
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
                cb.on(s.getProgress());
                cEnabled = 1;
                writeState();
                writeCfg();
            }
        });
        parent.addView(row);
        if (sIdx < sBars.length) sBars[sIdx++] = sb;
    }

    static void syncBars() {
        int[] vals = {cFlag, cRender, cTex, cShRes, cShDetail, cShDist, cShCasc, cShTrans, cSun, cAA,
                cSharpen, cFps, cView, cFoliage, cGrass, cAF, cSSR, cFx, cNQ, cLight, cNpc,
                cClouds, cBright, cSat, cCont};
        for (int i = 0; i < sBars.length && i < vals.length; i++) {
            if (sBars[i] != null) sBars[i].setProgress(vals[i]);
        }
    }
}
