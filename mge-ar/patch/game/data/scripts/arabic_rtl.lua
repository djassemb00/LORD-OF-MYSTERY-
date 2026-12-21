-- arabic_rtl.lua
-- Runtime RTL support for the Arabic translation of Monster Girl Encounters.
--
-- The CSV stores SHAPED Arabic (contextual presentation forms, U+FEE3 etc.) in
-- LOGICAL order.  LOVE 11.5 has no bidi engine, so this module:
--   * wraps logical text into lines using the active font's glyph advances,
--   * applies the Unicode Bidirectional Algorithm (RTL paragraph base,
--     W2-W7, N1/N2, I1/I2, L2 reordering, L4 mirroring) to each line,
--   * returns per-line visual order plus the logical index permutation so the
--     caller can keep colours attached to the right characters.
--
-- Only the character repertoire of this game is classified; unknown characters
-- fall back to ON/LTR behaviour, which is safe for ASCII markup.

local M = {}

local floor = math.floor
local byte = string.byte
local char = string.char

-- ---------------------------------------------------------------------------
-- Character classification (subset of UBA classes)
-- ---------------------------------------------------------------------------
local function classify(cp)
    if cp == 10 or cp == 13 then return 'B' end
    if cp == 32 or cp == 9 or cp == 160 then return 'WS' end
    -- Arabic blocks incl. presentation forms
    if (cp >= 0x0600 and cp <= 0x06FF) or (cp >= 0x0750 and cp <= 0x077F) or
       (cp >= 0x08A0 and cp <= 0x08FF) or (cp >= 0xFB50 and cp <= 0xFDFF) or
       (cp >= 0xFE70 and cp <= 0xFEFF) then
        if (cp >= 0x0660 and cp <= 0x0669) or (cp >= 0x06F0 and cp <= 0x06F9) then return 'AN' end
        if cp == 0x066B or cp == 0x066C then return 'AN' end
        return 'AL'
    end
    if cp >= 0x30 and cp <= 0x39 then return 'EN' end
    if (cp >= 0x41 and cp <= 0x5A) or (cp >= 0x61 and cp <= 0x7A) or
       (cp >= 0x00C0 and cp <= 0x024F) then return 'L' end
    if cp == 0x25 or cp == 0x066A or cp == 0x20AC then return 'ET' end
    if cp == 0x2B or cp == 0x2D then return 'ES' end
    if cp == 0x2E or cp == 0x2C or cp == 0x3A or cp == 0x2F then return 'CS' end
    return 'ON'
end

local MIRROR = {
    [0x28] = 0x29, [0x29] = 0x28,
    [0x5B] = 0x5D, [0x5D] = 0x5B,
    [0x7B] = 0x7D, [0x7D] = 0x7B,
    [0xAB] = 0xBB, [0xBB] = 0xAB,         -- guillemets
    [0x2039] = 0x203A, [0x203A] = 0x2039,
    [0x3C] = 0x3E, [0x3E] = 0x3C,         -- < >
    [0x300A] = 0x300B, [0x300B] = 0x300A,
}

-- ---------------------------------------------------------------------------
-- UTF-8 helpers (LuaJIT in LOVE has no utf8 library)
-- ---------------------------------------------------------------------------
local function decode(s)
    local cps = {}
    local i, n = 1, #s
    local k = 0
    while i <= n do
        local b = byte(s, i)
        local cp, len
        if b < 0x80 then cp, len = b, 1
        elseif b < 0xE0 then
            cp = ((b % 0x20) * 0x40) + (byte(s, i+1) % 0x40); len = 2
        elseif b < 0xF0 then
            cp = ((b % 0x10) * 0x1000) + ((byte(s, i+1) % 0x40) * 0x40) + (byte(s, i+2) % 0x40); len = 3
        else
            cp = ((b % 0x08) * 0x40000) + ((byte(s, i+1) % 0x40) * 0x1000) + ((byte(s, i+2) % 0x40) * 0x40) + (byte(s, i+3) % 0x40); len = 4
        end
        k = k + 1
        cps[k] = cp
        i = i + len
    end
    return cps
end

local function encode1(cp)
    if cp < 0x80 then
        return char(cp)
    elseif cp < 0x800 then
        return char(0xC0 + floor(cp / 0x40), 0x80 + (cp % 0x40))
    elseif cp < 0x10000 then
        return char(0xE0 + floor(cp / 0x1000), 0x80 + (floor(cp / 0x40) % 0x40), 0x80 + (cp % 0x40))
    else
        return char(0xF0 + floor(cp / 0x40000), 0x80 + (floor(cp / 0x1000) % 0x40),
                    0x80 + (floor(cp / 0x40) % 0x40), 0x80 + (cp % 0x40))
    end
end

M.decode = decode
M.encode1 = encode1
M.containsArabic = function(s)
    if s == nil then return false end
    local i, n = 1, #s
    while i <= n do
        local b = byte(s, i)
        if b >= 0xD8 and b <= 0xDB then return true end -- U+0600..U+06FF etc.
        if b >= 0xEF then
            -- check 3-byte lead: EF = U+F000..U+FFFF (presentation forms)
            if b == 0xEF then return true end
        end
        if b < 0x80 then i = i + 1
        elseif b < 0xE0 then i = i + 2
        elseif b < 0xF0 then i = i + 3
        else i = i + 4 end
    end
    return false
end

-- ---------------------------------------------------------------------------
-- UBA (simplified) for one paragraph line.  Returns:
--   outCps[k]  : codepoint at visual position k (mirrored where L4 applies)
--   outOrder[k] : logical index (1..n) of the character placed at visual k
-- ---------------------------------------------------------------------------
local function _embedding_dir(level)
    if level % 2 == 0 then return 'L' else return 'R' end
end

local function reorder(cps, baseLevel)
    local n = #cps
    local order = {}
    if n == 0 then return {}, {} end
    baseLevel = baseLevel or 1

    local t, lvl = {}, {}
    for i = 1, n do
        t[i] = classify(cps[i])
        lvl[i] = baseLevel
        order[i] = i
    end

    -- W2: EN after AL becomes AN
    local prevStrong = _embedding_dir(baseLevel)
    for i = 1, n do
        if t[i] == 'EN' and prevStrong == 'AL' then t[i] = 'AN' end
        if t[i] == 'R' or t[i] == 'L' or t[i] == 'AL' then prevStrong = t[i] end
    end
    -- W3: AL -> R
    for i = 1, n do
        if t[i] == 'AL' then t[i] = 'R' end
    end
    -- W4
    for i = 2, n - 1 do
        if t[i] == 'ES' and t[i-1] == 'EN' and t[i+1] == 'EN' then
            t[i] = 'EN'
        elseif t[i] == 'CS' and t[i-1] == t[i+1] and (t[i-1] == 'EN' or t[i-1] == 'AN') then
            t[i] = t[i-1]
        end
    end
    -- W5: ET adjacent to EN becomes EN
    for i = 1, n do
        if t[i] == 'EN' then
            local k = i - 1
            while k >= 1 and t[k] == 'ET' do t[k] = 'EN'; k = k - 1 end
            k = i + 1
            while k <= n and t[k] == 'ET' do t[k] = 'EN'; k = k + 1 end
        end
    end
    -- W6
    for i = 1, n do
        if t[i] == 'ET' or t[i] == 'ES' or t[i] == 'CS' then t[i] = 'ON' end
    end
    -- W7
    prevStrong = _embedding_dir(baseLevel)
    for i = 1, n do
        if t[i] == 'EN' and prevStrong == 'L' then t[i] = 'L' end
        if t[i] == 'L' or t[i] == 'R' then prevStrong = t[i] end
    end

    -- N1/N2
    local function strong(tp)
        if tp == 'R' or tp == 'EN' or tp == 'AN' then return 'R' end
        if tp == 'L' then return 'L' end
        return nil
    end
    local sor = _embedding_dir(baseLevel)
    local i = 1
    while i <= n do
        if t[i] == 'WS' or t[i] == 'ON' then
            local j = i
            while j <= n and (t[j] == 'WS' or t[j] == 'ON') do j = j + 1 end
            local before = sor
            if i > 1 then before = strong(t[i-1]) or sor end
            local after = sor
            if j <= n then after = strong(t[j]) or sor end
            local resolved
            if before == after then resolved = before else resolved = sor end
            for k = i, j - 1 do t[k] = resolved end
            i = j
        else
            i = i + 1
        end
    end

    -- I1/I2
    for i = 1, n do
        if _embedding_dir(lvl[i]) == 'L' then
            if t[i] == 'R' then lvl[i] = lvl[i] + 1
            elseif t[i] == 'EN' or t[i] == 'AN' then lvl[i] = lvl[i] + 2 end
        else
            if t[i] == 'L' or t[i] == 'EN' or t[i] == 'AN' then lvl[i] = lvl[i] + 1 end
        end
    end

    -- L2
    local maxLevel, minOdd = 0, 999
    for i = 1, n do
        if lvl[i] > maxLevel then maxLevel = lvl[i] end
        if lvl[i] % 2 == 1 and lvl[i] < minOdd then minOdd = lvl[i] end
    end
    if minOdd ~= 999 then
        local ocps = cps
        for level = maxLevel, minOdd, -1 do
            local s = 1
            while s <= n do
                if lvl[s] >= level then
                    local e = s
                    while e + 1 <= n and lvl[e+1] >= level do e = e + 1 end
                    local a, b = s, e
                    while a < b do
                        ocps[a], ocps[b] = ocps[b], ocps[a]
                        lvl[a], lvl[b] = lvl[b], lvl[a]
                        order[a], order[b] = order[b], order[a]
                        a = a + 1; b = b - 1
                    end
                    s = e + 1
                else
                    s = s + 1
                end
            end
        end
    end

    -- L4 mirroring
    for i = 1, n do
        if _embedding_dir(lvl[i]) == 'R' then
            local m = MIRROR[cps[i]]
            if m then cps[i] = m end
        end
    end
    return cps, order
end

M.reorder = reorder

-- ---------------------------------------------------------------------------
-- Public string-level helpers
-- ---------------------------------------------------------------------------
function M.line(str)
    if str == nil or str == '' then return str end
    local cps = decode(str)
    local out = reorder(cps, 1)
    local b = {}
    for i = 1, #out do b[i] = encode1(out[i]) end
    return table.concat(b)
end

function M.paragraph(str)
    if str == nil or str == '' then return str end
    local out = {}
    local pos = 1
    while true do
        local nl = str:find('\n', pos, true)
        local seg = nl and str:sub(pos, nl - 1) or str:sub(pos)
        out[#out+1] = M.line(seg)
        if not nl then break end
        pos = nl + 1
    end
    return table.concat(out, '\n')
end

-- ---------------------------------------------------------------------------
-- Font-metric based greedy wrapping (mirrors LOVE Font::getWrap)
--   cps   : array of codepoints
--   font  : LOVE Font object
--   limit : wrap width in pixels
-- Returns array of { s = firstIdx, e = lastIdx } (indices into cps, 1-based,
-- inclusive).  Hard '\n' (10) and '\r' (13) are not included in the ranges.
-- ---------------------------------------------------------------------------
local _advCache = setmetatable({}, { __mode = 'k' })
local _kernCache = setmetatable({}, { __mode = 'k' })

local function _fontMetrics(font)
    local m = _advCache[font]
    if m == nil then
        m = { adv = {}, kern = {} }
        _advCache[font] = m
        _kernCache[font] = m.kern
    end
    return m
end

local function _advance(m, font, cp)
    local w = m.adv[cp]
    if w == nil then
        if cp == 13 then
            w = 0
        else
            local ok, width = pcall(font.getWidth, font, encode1(cp))
            if ok and type(width) == 'number' then w = width else w = 0 end
        end
        m.adv[cp] = w
    end
    return w
end

local function _kerning(m, font, prevCp, cp)
    if prevCp == 0 then return 0 end
    local key = prevCp * 65536 + cp
    local k = m.kern[key]
    if k == nil then
        local ok, kk = pcall(font.getKerning, font, prevCp, cp)
        if ok and type(kk) == 'number' then k = kk else k = 0 end
        m.kern[key] = k
    end
    return k
end

function M.wrapRanges(cps, font, limit)
    local n = #cps
    local ranges = {}
    if n == 0 then return ranges end
    if font == nil then font = { getWidth = function() return 0 end, getKerning = function() return 0 end } end
    local m = _fontMetrics(font)
    if limit == nil or limit <= 0 then limit = 1e9 end

    local lineStart = 1
    local width = 0
    local lastSpace = nil
    local prev = 0
    local i = 1
    -- guard against pathological loops
    local guard = 0
    while i <= n do
        guard = guard + 1
        if guard > 100000 then break end
        local cp = cps[i]
        if cp == 13 then
            i = i + 1
        elseif cp == 10 then
            if i > lineStart then ranges[#ranges+1] = { s = lineStart, e = i - 1 }
            else ranges[#ranges+1] = { s = i, e = i - 1 } end
            lineStart = i + 1
            width = 0; lastSpace = nil; prev = 0
            i = i + 1
        else
            local cw = _advance(m, font, cp) + _kerning(m, font, prev, cp)
            local newWidth = width + cw
            if cp ~= 32 and newWidth > limit then
                if lastSpace ~= nil and lastSpace >= lineStart then
                    -- break at last space; the space itself is dropped
                    ranges[#ranges+1] = { s = lineStart, e = lastSpace - 1 }
                    lineStart = lastSpace + 1
                    width = 0; lastSpace = nil; prev = 0
                    i = lineStart
                elseif i > lineStart then
                    -- break before this char
                    ranges[#ranges+1] = { s = lineStart, e = i - 1 }
                    lineStart = i
                    width = 0; lastSpace = nil; prev = 0
                else
                    -- single char wider than the limit: keep it on its own line
                    width = newWidth
                    prev = cp
                    i = i + 1
                end
            else
                width = newWidth
                if cp == 32 then lastSpace = i end
                prev = cp
                i = i + 1
            end
        end
    end
    -- Like LOVE's Font::getWrap, always push the final (possibly empty) line:
    -- a trailing '\n' yields an extra blank line.
    if lineStart <= n then
        ranges[#ranges+1] = { s = lineStart, e = n }
    else
        ranges[#ranges+1] = { s = lineStart, e = n }
    end
    return ranges
end

-- Visual order for a slice cps[s..e].  Returns visual codepoints array and
-- logical-index mapping (values in s..e).
function M.visualRange(cps, s, e)
    if e < s then return {}, {} end
    local slice = {}
    for k = s, e do slice[k - s + 1] = cps[k] end
    local out, order = reorder(slice, 1)
    for k = 1, #order do order[k] = order[k] + s - 1 end
    return out, order
end

return M
