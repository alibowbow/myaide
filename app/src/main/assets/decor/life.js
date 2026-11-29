/*
  퍼레's life brain (퍼레 두뇌 2.0 3단계, "생명 두뇌 (게임 NPC 방식)"): needs that fill with time, the way a game's people want
  things (심심함 bored, 졸림 sleepy, 궁금함 curious, 보고 싶음 fond, 놀고 싶음 playful), 0 to 1; what 퍼레 does by itself is chosen
  by how much it would answer them (a utility score, still by chance among the good ones), and doing it eases them. A slow mood
  follows from them. A director keeps it quiet when the user does not answer what it says (two lines in a row with no touch:
  ten minutes of quiet, the third line not said) and lets it come close when they have time. Until then its acts were picked at random, the one need
  being its heart.

  board.js asks: LIFE.choose(options) for its next act, LIFE.wantsPlay(), LIFE.quiet(), LIFE.spoke() (may it say a line by
  itself now); tells: LIFE.felt(kind), LIFE.touched(). talk.js reads LIFE.needs() for its need- tags. The page reports LIFE.needs() and LIFE.mood() to the app now and
  then (상황판, so the talking brain knows how 퍼레 is). Pure: no page, no timers of its own; kept in localStorage.
*/
const LIFE = (() => {
  // Minutes for each need to fill from nothing (sleepy fills three times faster late at night).
  const FILL = {bored: 40, sleepy: 300, curious: 60, fond: 90, playful: 45};
  // How much each act eases each need (a negative eases nothing; a nap eases sleep, a hello eases missing the user …).
  const EASES = {
    play: {playful: .8, bored: .7, curious: .2}, nap: {sleepy: .9, bored: .2},
    dance: {playful: .4, bored: .4}, spin: {playful: .5, bored: .3}, joy: {playful: .4, fond: .1}, motion: {playful: .25, bored: .25},
    face: {bored: .12}, wiggle: {playful: .15, bored: .1}, stretch: {sleepy: .1, bored: .1}, yawn: {sleepy: .05},
    around: {curious: .5, bored: .15}, puzzled: {curious: .3}, tilt: {curious: .2}, rainy: {curious: .2},
    seek: {fond: .6, bored: .2}, wave: {fond: .35}, nod: {fond: .1},
    sulk: {}, rumble: {}, munch: {}, shiver: {}, fan: {},
  };
  const KEYS = Object.keys(FILL);
  let s = load();
  function load() {
    let o = {};
    try { o = JSON.parse(localStorage.getItem("gyeotLife") || "{}") || {}; } catch (e) { o = {}; }
    const out = {at: Number(o.at) || Date.now(), ignored: Number(o.ignored) || 0, quietUntil: Number(o.quietUntil) || 0, spokeAt: Number(o.spokeAt) || 0, touchedAt: Number(o.touchedAt) || 0};
    KEYS.forEach(k => { const v = Number(o[k]); out[k] = isFinite(v) ? Math.max(0, Math.min(1, v)) : .3; });
    return out;
  }
  function save() { try { localStorage.setItem("gyeotLife", JSON.stringify(s)); } catch (e) {} }
  /** The needs filled for the time since last asked (at most a day's worth). */
  function tick(now) {
    const t = now || Date.now(), min = Math.max(0, Math.min(1440, (t - s.at) / 60000)), h = new Date(t).getHours(), late = h >= 22 || h < 7;
    KEYS.forEach(k => { s[k] = Math.min(1, s[k] + min / FILL[k] * (k === "sleepy" && late ? 3 : 1)); });
    s.at = t;
  }
  function ease(kind, by) {
    const e = EASES[kind] || {};
    KEYS.forEach(k => { if (e[k] > 0) s[k] = Math.max(0, s[k] - e[k] * (by || 1)); });
  }
  /** How well an act answers the needs now: a little for any act, more the more it eases what is wanted. */
  function utility(kind) {
    const e = EASES[kind] || {}; let u = .12;
    KEYS.forEach(k => { if (e[k] > 0) u += s[k] * e[k] * 2; });
    return u;
  }
  /**
    The next act among options (a kind may come several times: the home's own reasons, music for a dance …): each weighed by
    how often it came and by its utility squared, so what is wanted most comes first but not always.
  */
  function choose(options, random) {
    tick();
    const counts = {}; (options || []).forEach(o => { counts[o] = (counts[o] || 0) + 1; });
    const kinds = Object.keys(counts); if (!kinds.length) return "";
    let total = 0; const w = kinds.map(k => { const x = counts[k] * Math.pow(utility(k), 2); total += x; return x; });
    let r = (random || Math.random)() * total;
    for (let i = 0; i < kinds.length; i++) { r -= w[i]; if (r <= 0) return kinds[i]; }
    return kinds[kinds.length - 1];
  }
  /** Whether it feels like a play now (bored or playful enough; the rest of the time it may only stroll and look about). */
  function wantsPlay(random) { tick(); const want = Math.max(s.playful, s.bored); return want >= .55 || (random || Math.random)() < .25 + want * .5; }
  /** It did this (eases what it answers). */
  function felt(kind) { tick(); ease(kind); save(); }
  /** The user touched or talked to it: missing them eases, and the quiet the director kept ends. */
  function touched() { tick(); ease("seek"); s.bored = Math.max(0, s.bored - .2); s.ignored = 0; s.quietUntil = 0; s.touchedAt = Date.now(); save(); }
  /**
    It is about to say something by itself: true when it may. The line before, left untouched (no touch since, 20 seconds
    on), counts as unanswered; two in a row and it keeps quiet ten minutes, this one too (false).
  */
  function spoke() {
    const t = Date.now();
    if (s.spokeAt && t - s.spokeAt > 20000 && s.touchedAt < s.spokeAt) s.ignored++; else if (s.touchedAt >= s.spokeAt) s.ignored = 0;
    if (s.ignored >= 2) { s.quietUntil = t + 600000; s.ignored = 0; s.spokeAt = 0; save(); return false; }
    s.spokeAt = t; save(); return true;
  }
  function quiet() { return Date.now() < s.quietUntil; }
  /** The needs now (0–1), for talk.js tags and the app's 상황판. */
  function needs() { tick(); const o = {}; KEYS.forEach(k => { o[k] = Math.round(s[k] * 100) / 100; }); return o; }
  /** Its mood in a word, from its strongest need ("" when none is strong). */
  function mood() {
    tick(); let top = "", most = .7;
    KEYS.forEach(k => { if (s[k] > most) { most = s[k]; top = k; } });
    return {bored: "심심", sleepy: "졸림", curious: "궁금", fond: "보고 싶음", playful: "신남"}[top] || "";
  }
  return {choose, wantsPlay, felt, touched, spoke, quiet, needs, mood, utility, tick, EASES, set: (k, v) => { s[k] = v; }};
})();
