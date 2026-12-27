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
      local okw, errw = pcall(function()
        -- 关键分辨率 CVar：每秒强制校验，并把变化写 spc_var.log
        local WATCH = { "r.ScreenPercentage", "r.MobileContentScaleFactor", "r.Mobile.DesiredResX",
                        "r.Mobile.DesiredResY", "r.DynamicRes.OperationMode",
                        "r.DynamicRes.MinScreenPercentage", "r.DynamicRes.MaxScreenPercentage",
                        "r.SecondaryScreenPercentage.GameViewport", "r.MotionBlurQuality",
                        "r.DefaultFeature.MotionBlur", "sg.ResolutionQuality" }
        if _G.__spc_watch_prev == nil then _G.__spc_watch_prev = {} end
        local wp = _G.__spc_watch_prev
        for wi = 1, #WATCH do
          local k = WATCH[wi]
          local cur = read_cv(k)
          if cur ~= nil then
            if wp[k] ~= cur then
              pcall(function()
                local vf = io.open(BASE .. "spc_var.log", "a")
                if vf then vf:write(string.format("%.1f %s %s -> %s\n", os.clock(), k, tostring(wp[k]), tostring(cur))); vf:close() end
              end)
              wp[k] = cur
            end
          end
        end
        -- 若游戏把关键分辨率 CVar 改走，立即拉回配置值
        for wi = 1, #WATCH do
          local k = WATCH[wi]
          local want = prev[k]
          if want then
            local exp = tonumber(want)
            if exp then
              local cur = read_cv(k)
              if not (cur and near(cur, exp)) then
                pcall(function() setcv(k .. " " .. want) end)
              end
            end
          end
        end
      end)
      if not okw then
        pcall(function()
          local ef = io.open(BASE .. "spc_err.txt", "w")
          if ef then ef:write(tostring(errw)); ef:close() end
        end)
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
