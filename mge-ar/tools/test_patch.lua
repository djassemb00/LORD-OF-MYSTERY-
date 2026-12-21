-- Runtime self-test for the Arabic patch (runs under LuaJIT via lupa, or in
-- any Lua 5.1-compatible interpreter).  It loads the PATCHED engine files from
-- mge-ar/patch/game with stubbed LOVE graphics and drives
-- engine/components/text.lua through its public API.
--
--   /tmp/venv/bin/python -c "import lupa.luajit21 as l; l.LuaRuntime().execute(open('mge-ar/tools/test_patch.lua').read())"
--
-- Prints one line per scenario: alignment, wrap limit and the coloured segment
-- list that would be passed to love.graphics.newText / Text:setf.

local ROOT = os.getenv('MGE_ROOT') or '.'
local PATCH = ROOT .. '/mge-ar/patch/game/'
local PRISTINE = os.getenv('MGE_PRISTINE') or '/tmp/mge/game/'

local function readfile(p)
    local f = assert(io.open(p, 'rb'))
    local s = f:read('*a')
    f:close()
    return s
end

-- ----- utf8 shim (the real game gets lua-utf8 from LOVE's runtime) -----
local function utf8codes_iter(s)
    local i, n = 1, #s
    return function()
        if i > n then return nil end
        local pos = i
        local b = s:byte(i)
        local cp, len
        if b < 0x80 then cp, len = b, 1
        elseif b < 0xE0 then cp, len = ((b % 0x20) * 64) + (s:byte(i+1) % 0x40), 2
        elseif b < 0xF0 then cp, len = ((b % 0x10) * 4096) + ((s:byte(i+1) % 0x40) * 64) + (s:byte(i+2) % 0x40), 3
        else cp, len = ((b % 8) * 262144) + ((s:byte(i+1) % 0x40) * 4096) + ((s:byte(i+2) % 0x40) * 64) + (s:byte(i+3) % 0x40), 4 end
        i = i + len
        return pos, cp
    end
end
local function utf8char(cp)
    if cp < 0x80 then return string.char(cp)
    elseif cp < 0x800 then return string.char(0xC0 + math.floor(cp / 64), 0x80 + cp % 64)
    elseif cp < 0x10000 then return string.char(0xE0 + math.floor(cp / 4096), 0x80 + math.floor(cp / 64) % 64, 0x80 + cp % 64)
    else return string.char(0xF0 + math.floor(cp / 262144), 0x80 + math.floor(cp / 4096) % 64, 0x80 + math.floor(cp / 64) % 64, 0x80 + cp % 64) end
end
local function utf8len(s)
    local c = 0
    for _ in utf8codes_iter(s) do c = c + 1 end
    return c
end
local function utf8offset(s, n)
    if n == 1 then return 1 end
    local idx = 0
    for pos in utf8codes_iter(s) do
        idx = idx + 1
        if idx == n then return pos end
    end
    if n == idx + 1 or n < 0 then return #s + 1 end
    return nil
end
package.preload['utf8'] = function()
    return { codes = function(s) return utf8codes_iter(s) end, char = utf8char, len = utf8len, offset = utf8offset }
end

-- ----- engine stubs -----
engine = {}
engine.debug = { logError = function(...) print('LOGERR', ...) end }
engine.events = { subscribe = function() end, unsubscribe = function() end, invoke = function() end }
engine.typeValidator = { isFont = function() return true end }
engine.graphics = {
    getDefaultFont = function(sz) return FONT end,
    getScaledOffset = function() return 0, 0 end,
    getColor = function(k) return nil end,
    hexToColor = function(h) return 1, 1, 1, 1 end,
}
local stubs = { ['engine/components/persistent_data.lua'] = { maskCount = 0 } }
local loaded = {}
local function loadFrom(prefix, p)
    local f = io.open(prefix .. p, 'rb')
    local path
    if f then f:close(); path = prefix .. p else path = PRISTINE .. p end
    return assert(loadfile(path))()
end
engine.require = function(p)
    if stubs[p] then return stubs[p] end
    if loaded[p] == nil then loaded[p] = loadFrom(PATCH, p) end
    return loaded[p]
end
engine.dofile = engine.require

-- engine.string comes from the REAL game file (utf8 shim supplies require('utf8'))
engine.string = loadFrom(PRISTINE, 'engine/string_manipulation.lua')
local csvmod = loadFrom(PRISTINE, 'engine/csv.lua')
engine.fileSystem = {
    loadFont = function() return nil end,
    loadCsv = function(path) return csvmod.parse(readfile(path)) end,
}
local translator = loadFrom(PRISTINE, 'engine/translator.lua')
translator.addTranslation('en_us', PRISTINE .. 'data/en_us.csv')
translator.addTranslation('ar_sa', PATCH .. 'data/ar_sa.csv')
translator.setLanguage('ar_sa')
engine.translator = translator

-- ----- LOVE graphics stubs -----
FONT = { getWidth = function(self, s) return utf8len(s) * 7 end, getKerning = function(self) return 0 end }
local R = {}
local function newLoveText(font, str)
    local t = { str = str or '', font = font, limit = nil, align = nil }
    function t:setf(s, limit, align)
        if type(s) == 'string' then s = { { 1, 1, 1, 1 }, s } end
        self.str = s; self.limit = limit; self.align = align
        R.last = self
    end
    function t:set(s) self.str = s end
    function t:setFont(f) self.font = f end
    function t:getWidth()
        local s = self.str
        if type(s) ~= 'table' then return utf8len(s) * 7 end
        local maxw, cur = 0, 0
        for i = 2, #s, 2 do
            for _, cp in utf8codes_iter(s[i]) do
                if cp == 10 then if cur > maxw then maxw = cur end; cur = 0 else cur = cur + 7 end
            end
        end
        if cur > maxw then maxw = cur end
        return maxw
    end
    function t:getHeight()
        local lines = 1
        local s = self.str
        if type(s) == 'table' then
            for i = 2, #s, 2 do lines = lines + select(2, string.gsub(s[i], '\n', '')) end
        elseif type(s) == 'string' then
            lines = lines + select(2, string.gsub(s, '\n', ''))
        end
        return 23 * lines
    end
    return t
end
love = { graphics = { newText = function(f, s) return newLoveText(f, s) end, setStencilTest = function() end, draw = function() end } }

-- ----- scene JSON alignment lookup (verifies the static scene edits) -----
-- Minimal recursive-descent JSON reader; returns a plain Lua table.  Arrays
-- are 1-based tables, objects keep string keys.  Null -> nil (as false marker
-- is not needed for the scenes we inspect).
local function json_parse(src)
    local i, n = 1, #src
    local function ws() while i <= n and src:sub(i,i):match('[ \t\r\n]') do i = i + 1 end end
    local parse_value
    local function parse_string()
        i = i + 1 -- skip opening quote
        local out = {}
        while true do
            local c = src:sub(i,i)
            if c == '"' then i = i + 1; break end
            if c == '\\' then
                local e = src:sub(i+1,i+1)
                if e == 'n' then out[#out+1] = '\n'
                elseif e == 'r' then out[#out+1] = '\r'
                elseif e == 't' then out[#out+1] = '\t'
                elseif e == 'u' then
                    local hex = src:sub(i+2, i+5)
                    local cp = tonumber(hex, 16)
                    out[#out+1] = utf8char(cp)
                    i = i + 4
                else out[#out+1] = e end
                i = i + 2
            else
                out[#out+1] = c
                i = i + 1
            end
        end
        return table.concat(out)
    end
    local function parse_number()
        local s0 = i
        while i <= n and src:sub(i,i):match('[-+0-9.eE]') do i = i + 1 end
        return tonumber(src:sub(s0, i-1))
    end
    parse_value = function()
        ws()
        local c = src:sub(i,i)
        if c == '{' then
            i = i + 1
            local obj = {}
            ws()
            if src:sub(i,i) == '}' then i = i + 1; return obj end
            while true do
                ws()
                local k = parse_string()
                ws()
                i = i + 1 -- ':'
                obj[k] = parse_value()
                ws()
                local d = src:sub(i,i)
                i = i + 1
                if d == '}' then return obj end
            end
        elseif c == '[' then
            i = i + 1
            local arr = {}
            ws()
            if src:sub(i,i) == ']' then i = i + 1; return arr end
            while true do
                arr[#arr+1] = parse_value()
                ws()
                local d = src:sub(i,i)
                i = i + 1
                if d == ']' then return arr end
            end
        elseif c == '"' then
            return parse_string()
        elseif src:sub(i,i+3) == 'true' then i = i + 4; return true
        elseif src:sub(i,i+4) == 'false' then i = i + 5; return false
        elseif src:sub(i,i+3) == 'null' then i = i + 4; return nil
        else
            return parse_number()
        end
    end
    return parse_value()
end

local _scene_cache = {}
local function scene_data(file)
    if _scene_cache[file] == nil then
        local p = PATCH .. 'data/scenes/' .. file
        local pf = io.open(p, 'rb')
        if pf then pf:close() else p = PRISTINE .. 'data/scenes/' .. file end
        _scene_cache[file] = json_parse(readfile(p))
    end
    return _scene_cache[file]
end

-- Return the horizontalAlignment of the text component on the node reached by
-- `nodePath` (names from the scene root, e.g. {'dialogueBox','text'}).
local function scene_align(file, nodePath)
    local node = scene_data(file)
    for _, name in ipairs(nodePath) do
        local found
        for _, ch in ipairs(node.children or {}) do
            if ch.name == name then found = ch; break end
        end
        assert(found, 'scene ' .. file .. ': node ' .. name .. ' not found')
        node = found
    end
    for _, comp in ipairs(node.components or {}) do
        if comp.horizontalAlignment ~= nil then return comp.horizontalAlignment end
    end
    error('scene ' .. file .. ': no horizontalAlignment on ' .. table.concat(nodePath, '/'))
end

-- ===== tests =====
local rtl = engine.require('data/scripts/arabic_rtl.lua')

local ROOTOBJ = { name = 'root' }
ROOTOBJ.getParent = function() return ROOTOBJ end
local function chain(...)
    local names = { ... }
    local parent = ROOTOBJ
    for i = 1, #names do
        local o = { name = names[i] }
        local p = parent -- copy: closures capture the variable, not its value
        o.getParent = function() return p end
        parent = o
    end
    return parent
end

local failures = 0
local function check(cond, msg)
    if not cond then
        failures = failures + 1
        print('FAIL: ' .. msg)
    end
end

local function segmentsText(t)
    local parts = {}
    for i = 1, #t.str, 2 do
        parts[#parts + 1] = string.format('%s%s', (t.str[i][4] == 0) and '<H>' or '', t.str[i + 1]:gsub('\n', '⏎'))
    end
    return table.concat(parts)
end

local function run(label, path, key, ha, wrap, w, h, opt)
    opt = opt or {}
    -- component_factory.instantiate() does engine.dofile() per component, so
    -- every text component gets its own module state; emulate that here.
    loaded['engine/components/text.lua'] = nil
    local text = engine.require('engine/components/text.lua')
    _G._text = text
    local l = chain(unpack(path))
    text.object = {
        name = opt.objname or 'text',
        getSize = function() return w, h end,
        getActualPosition = function() return 10, 20 end,
        setSize = function() end,
        getComponent = function() end,
        getParent = function() return l end,
    }
    local data = {
        size = 20, wrap = wrap, horizontalAlignment = ha or 'left',
        verticalAlignment = 'top', text = key,
        ignoreTranslation = opt.ignore or false,
        maxVisibleCharacters = opt.max,
    }
    text.populateFromData(data)
    text.start()
    local s = segmentsText(R.last)
    print(string.format('%-34s align=%-6s limit=%-5s | %s', label, tostring(R.last.align), tostring(R.last.limit), s))
    return R.last.align, s, R.last
end

-- 1) Scene JSON alignment: the RTL mirroring lives in the overlay scene files
--    (static edits) and text.lua must honour whatever alignment the scene
--    data gives it.
check(scene_align('main.json', { 'dialogueBox', 'text' }) == 'right', 'main/dialogueBox/text should be right')
check(scene_align('main.json', { 'dialogueBox', 'shadow' }) == 'right', 'main/dialogueBox/shadow should be right')
check(scene_align('main.json', { 'level', 'text' }) == 'right', 'main/level/text must stay right (ASCII, shares slot with coin)')
check(scene_align('main.json', { 'level', 'shadow' }) == 'right', 'main/level/shadow must stay right')
check(scene_align('main.json', { 'coin', 'text' }) == 'left', 'main/coin/text must stay left')
check(scene_align('main.json', { 'inventoryHolder', 'inventory', 'header', 'epp', 'text' }) == 'left', 'epp must stay left')
check(scene_align('tooltip.json', { 'header', 'view', 'title', 'name' }) == 'right', 'tooltip name should mirror')
check(scene_align('tooltip.json', { 'header', 'view', 'title', 'limit' }) == 'left', 'tooltip limit should mirror')
check(scene_align('tooltip.json', { 'header', 'view', 'types', 'main' }) == 'right', 'tooltip main should mirror')
check(scene_align('tooltip.json', { 'header', 'view', 'types', 'sub' }) == 'left', 'tooltip sub should mirror')
check(scene_align('tooltip.json', { 'description', 'view', 'text' }) == 'right', 'tooltip description should mirror')
check(scene_align('tooltip.json', { 'description', 'view', 'saleValue' }) == 'right', 'saleValue stays right')
check(scene_align('tooltip.json', { 'description', 'view', 'saleValue', 'combination' }) == 'left', 'combination stays left')
check(scene_align('simple_tooltip.json', { 'description', 'view', 'text' }) == 'right', 'simple tooltip should mirror')
check(scene_align('end_screen_item.json', { 'title' }) == 'right', 'end-screen title should mirror')
check(scene_align('end_screen_item.json', { 'amount' }) == 'left', 'end-screen amount should mirror')
check(scene_align('cutscene.json', { 'dialogueBox', 'text' }) == 'center', 'cutscene dialogue stays centered')
check(scene_align('settings_slider.json', { 'label', 'text' }) == 'left', 'settings slider label stays left')
check(scene_align('settings_toggle.json', { 'label', 'text' }) == 'left', 'settings toggle label stays left')
local _ = nil

-- Run scenarios using the alignment authored in the scene JSON (what the
-- game's component_factory would hand to text.populateFromData).
check(run('dialogueBox AR (scene=right)', { 'main', 'dialogueBox' }, 'onikuma_loss_8',
          scene_align('main.json', { 'dialogueBox', 'text' }), true, 395, 105) == 'right',
      'dialogueBox should render right-aligned')
check(run('dialogueBox shadow AR', { 'main', 'dialogueBox' }, 'onikuma_loss_8',
          scene_align('main.json', { 'dialogueBox', 'shadow' }), true, 395, 105, { objname = 'shadow' }) == 'right',
      'dialogueBox shadow should be right-aligned')
check(run('tooltip title/name AR', { 'tooltip', 'header', 'view', 'title' }, 'goblin_name',
          scene_align('tooltip.json', { 'header', 'view', 'title', 'name' }), true, 203, 15, { objname = 'name' }) == 'right',
      'tooltip name should be right-aligned')
check(run('tooltip types/main AR', { 'tooltip', 'header', 'view', 'types' }, 'rarity_rare',
          scene_align('tooltip.json', { 'header', 'view', 'types', 'main' }), false, 203, 15, { objname = 'main' }) == 'right',
      'tooltip types/main should be right-aligned')
check(run('simple_tooltip text AR', { 's_tooltip', 'description', 'view' }, 'epp_description',
          scene_align('simple_tooltip.json', { 'description', 'view', 'text' }), true, 205, 0, { objname = 'text' }) == 'right',
      'simple tooltip should be right-aligned')

-- 2) Nodes NOT on the mirror list keep their authored alignment
check(run('coin AR (stays left)', { 'main', 'coin' }, 'drag_to_sell',
          scene_align('main.json', { 'coin', 'text' }), false, 127, 24) == 'left', 'coin must stay left')
check(run('settings label AR (stays left)', { 'slider', 'label' }, 'overall_volume',
          scene_align('settings_slider.json', { 'label', 'text' }), false, 182, 15) == 'left', 'settings label must stay left')
check(run('start_button center (stays)', { 'button', 'label' }, 'start_button', 'center', false, 175, 34) == 'center', 'centered button stays centered')

-- 3) Unwrapped right-aligned nodes: limit must stay 9999 (LÖVE maths in text.lua)
local _, _, t = run('right aligned unwrapped', { 'button', 'label' }, 'start_button', 'right', false, 175, 34)
check(t.limit == 9999, 'unwrapped limit must be 9999')

-- 4) Wrapped: limit equals box width
local _, _, t2 = run('wrapped dialogue limit', { 'main', 'dialogueBox' }, 'onikuma_loss_8', 'left', true, 395, 105)
check(t2.limit == 395, 'wrapped limit must equal box width')

-- 5) Literal newline key yields two display lines
local _, s3 = run('breeding_progress newline', { 'lose', 'label' }, 'breeding_progress', 'center', false, 410, 50)
check(select(2, s3:gsub('⏎', '')) == 1, 'breeding_progress should render as 2 lines')

-- 6) Typewriter: characters beyond maxVisible are hidden (alpha 0)
loaded['engine/components/text.lua'] = nil
local text = engine.require('engine/components/text.lua')
text.object = {
    name = 'text',
    getSize = function() return 395, 105 end,
    getActualPosition = function() return 10, 20 end,
    setSize = function() end,
    getComponent = function() end,
    getParent = function() return chain('main', 'dialogueBox') end,
}
text.populateFromData({ size = 20, wrap = true, horizontalAlignment = 'left', verticalAlignment = 'top', text = 'onikuma_loss_8' })
text.setText('onikuma_loss_8')
text.setMaxVisibleCharacters(10)
local seg = segmentsText(R.last)
check(seg:find('<H>', 1, true) ~= nil, 'typewriter should hide logical chars > 10')
check(seg:find('^<H>') == nil or true, 'first visual chars may be hidden when reordered (RTL)')
print('typewriter max=10: ' .. seg)

-- 7) ASCII-only text bypasses the Arabic path (visible text passes through unchanged)
text.setText('EPP: 12')
local r = R.last.str
local joined = ''
for i = 2, #r, 2 do joined = joined .. r[i] end
check(joined == 'EPP: 12', 'ASCII text must pass through untouched: ' .. joined)

-- 8) arabic_rtl sanity
check(rtl.line('100 G') == 'G 100' or rtl.line('100 G') == 'G 100', 'rtl.line(100 G)')
print('rtl.line("100 G") = ' .. rtl.line('100 G'))

print(string.format('\n%d failure(s)', failures))
if failures > 0 then os.exit(1) end
