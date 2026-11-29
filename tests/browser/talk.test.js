/*
  퍼레's preset words (app/src/main/assets/decor/talk.js), with no browser: every line of every pool passes TALK.never (퍼레 두뇌
  2.0 3단계 프리셋 정리: no money, chores, unasked cheering, questions about what 퍼레 cannot know, or "기억해 둘게" from a line
  that remembers nothing), and the rule itself catches what it should (it failed on the lines it was written for).
*/
const assert = require('assert');
const fs = require('fs');
const path = require('path');
const TALK = new Function(fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/decor/talk.js'), 'utf8') + '; return TALK;')();
let failed = 0;
function check(name, fn) { try { fn(); console.log('PASS ' + name); } catch (e) { failed++; console.log('FAIL ' + name + '\n    ' + e.message); } }

check('every preset line keeps 퍼레\'s rules', () => {
  const bad = [];
  for (const pool of TALK.pools()) for (const line of TALK.lines(pool)) { const why = TALK.never(line, pool); if (why) bad.push(why + ' · ' + pool + ' · ' + line); }
  assert.deepStrictEqual(bad, [], bad.join('\n    '));
});
check('the rule catches what it is for, and lets the rest by', () => {
  for (const [line, why] of [["응원하고 있었어, 파이팅!", "nag"], ["오, 기억해 둘게!", "fakeMemory"], ["오늘 점심 뭐 먹었어?", "unknowable"], ["사진 파일 좀 정리하자", "chores"], ["비트코인 올랐대", "money"]])
    assert.strictEqual(TALK.never(line, "tap"), why, line);
  for (const line of ["별이 돈다…", "후~ 돈다 돈다", "생각 정리 중…", "기다리면서 탐험 일지 정리했어", "오, 그랬구나!"]) assert.strictEqual(TALK.never(line, "tap"), "", line);
  assert.strictEqual(TALK.never("힘내라 힘! 퍼레 응원단!", "play:cheerleader"), "", "a play of cheering is a play");
});
// 생명 두뇌 (life.js, 퍼레 두뇌 2.0 3단계): needs fill with time, what it does follows them, doing it eases them, and the director.
const store = {};
global.localStorage = {getItem: k => store[k] == null ? null : store[k], setItem: (k, v) => { store[k] = String(v); }};
const LIFE = new Function(fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/decor/life.js'), 'utf8') + '; return LIFE;')();
check('its needs fill with time and its acts follow them', () => {
  ['bored', 'sleepy', 'curious', 'fond', 'playful'].forEach(k => LIFE.set(k, 0));
  LIFE.set('at', Date.now() - 45 * 60000);
  const n = LIFE.needs();
  assert(n.playful >= .99 && n.bored >= .99 && n.sleepy < .5, 'after 45 minutes alone: ' + JSON.stringify(n));
  ['bored', 'sleepy', 'curious', 'fond', 'playful'].forEach(k => LIFE.set(k, 0)); LIFE.set('fond', 1);
  let seek = 0; for (let i = 0; i < 400; i++) if (LIFE.choose(['tilt', 'tilt', 'nod', 'stretch', 'seek']) === 'seek') seek++;
  assert(seek > 200, 'missing the user, it mostly comes to say hello: ' + seek + '/400');
  LIFE.felt('seek'); assert(LIFE.needs().fond < .5, 'saying hello eased it');
  ['bored', 'sleepy', 'curious', 'fond', 'playful'].forEach(k => LIFE.set(k, 0)); LIFE.set('sleepy', .9);
  assert.strictEqual(LIFE.mood(), '졸림');
  let wants = 0; for (let i = 0; i < 200; i++) if (LIFE.wantsPlay()) wants++;
  assert(wants < 90, 'not bored or playful: few plays (' + wants + '/200)');
});
check('the director: two lines unanswered and it keeps quiet; a touch ends it', () => {
  LIFE.set('spokeAt', 0); LIFE.set('touchedAt', 0); LIFE.set('ignored', 0); LIFE.set('quietUntil', 0);
  assert.strictEqual(LIFE.spoke(), true, 'the first line is said');
  LIFE.set('spokeAt', Date.now() - 60000);
  assert.strictEqual(LIFE.spoke(), true, 'the second is said (the first was not answered)');
  LIFE.set('spokeAt', Date.now() - 60000);
  assert.strictEqual(LIFE.spoke(), false, 'two unanswered: the third is not said');
  assert(LIFE.quiet(), 'quiet after the second unanswered line');
  LIFE.touched(); assert(!LIFE.quiet(), 'a touch ends the quiet');
});
if (failed) { console.log(failed + ' failed'); process.exit(1); }
