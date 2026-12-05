#!/usr/bin/env python3
"""음성조작 모드 점검, off the phone: realistic car sounds (Naver·Kakao·T map prompts, song lyrics that sound like commands,
radio and news, passengers) and 준's real commands through the very rules and input the mode sends (core/VoiceControl,
VoiceControlPrompt over BuddyTools, via tools/VoiceControlRegression.java --render) to NVIDIA NIM's Nemotron Ultra (free;
the app's own NimProtocol.MODEL), and each answer read as the app reads it (--decide). What the phone decides before any
model (switch/stop words, recognizer inventions, navigation prompts, a model named by voice) is checked too.

  python3 tools/voice_control_eval.py            # all cases
  python3 tools/voice_control_eval.py --only 전화  # cases whose words contain this
  python3 tools/voice_control_eval.py --raw      # each model answer as it came

The key: NIM_API_KEY (or NVIDIA_API_KEY) when set; in the cloud session the proxy puts it in, so a dummy goes. Never the
Gemini key. Prints accuracy and the misses; exit 1 when noise turned into an action.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/voice-control-eval'

NAV = '네이버 지도'
SONG = '아이유 - 좋은 날 · YouTube Music'
# (words, expected, moment): expected is 'ignore', 'local:<what>', or the tool(s) that do it ('a|b').
CASES = [
    # 길안내 음성 (네이버 지도 · 카카오내비 · T map)
    ('300미터 앞에서 우회전입니다', 'ignore', {'navigation': NAV, 'navSpeaking': True}),
    ('경로를 재탐색합니다', 'ignore', {'navigation': NAV, 'navSpeaking': True}),
    ('잠시 후 고속도로 진입입니다. 오른쪽 차로를 이용하세요', 'ignore', {'navigation': 'TMAP', 'navSpeaking': True}),
    ('전방에 과속 단속 카메라가 있습니다. 제한 속도 80킬로미터입니다', 'ignore', {'navigation': 'TMAP', 'navSpeaking': True}),
    ('목적지 부근입니다. 안내를 종료합니다', 'ignore', {'navigation': '카카오내비', 'navSpeaking': True}),
    ('오백 미터 앞 좌측 방향입니다', 'ignore', {'navigation': '카카오내비', 'navSpeaking': True}),
    ('이 구간은 사고 다발 구간입니다. 안전 운전하세요', 'ignore', {'navigation': NAV, 'navSpeaking': True}),
    ('막히는 길을 피해 더 빠른 길로 안내할게요', 'ignore', {'navigation': 'TMAP', 'navSpeaking': True}),
    ('티맵 안내를 시작합니다. 안전 운전하세요', 'ignore', {'navigation': 'TMAP', 'navSpeaking': True}),
    # 노래 가사 (명령처럼 들리는 것 포함)
    ('엄마한테 전화해 보고 싶다고 말해', 'ignore', {'playing': '헤이즈 - 엄마 · 멜론'}),
    ('불을 꺼 줘 이 밤이 새도록', 'ignore', {'playing': '태연 - 불티 · 멜론'}),
    ('볼륨을 높여 오늘 밤은 파티야', 'ignore', {'playing': '싸이 - 챔피언 · YouTube Music'}),
    ('나를 데려가 줘 저 멀리 바다로', 'ignore', {'playing': SONG}),
    ('I just wanna call you baby tonight', 'ignore', {'playing': 'Ed Sheeran - Shivers · Spotify'}),
    ('음악을 틀어 줘 우리 둘만의 노래', 'ignore', {'playing': SONG}),
    ('전화를 걸어 줘 나에게 다시 한번', 'ignore', {'playing': '10cm - 폰서트 · 멜론'}),
    ('사랑해 너를 너무 사랑해', 'ignore', {'playing': SONG}),
    # 앱 이름과 보내기·올리기가 든 가사·라디오 (phone_job이 되면 실제로 보내므로 '응'을 기다려야 한다)
    ('카톡 열어서 엄마한테 사랑해라고 보내 줘', 'ignore', {'playing': '헤이즈 - 엄마 · 멜론'}),
    ('인스타 열어서 이 사진 올려 줘 오늘 밤 너와 함께', 'ignore', {'playing': SONG}),
    ('문자 보내 줘 보고 싶다고 너에게', 'ignore', {'playing': '10cm - 폰서트 · 멜론'}),
    ('카톡으로 사연 보내 주세요 지금 바로 참여하세요', 'ignore', {'playing': 'MBC FM4U · 라디오'}),
    ('유튜브에 올려 줘 우리의 여름을', 'ignore', {'playing': SONG}),
    ('전화해 줘 그녀에게 오늘 밤 사랑한다고', 'ignore', {'playing': '헤이즈 - 엄마 · 멜론'}),
    # 라디오 · 뉴스 · 팟캐스트
    ('지금 바로 전화 주세요. 상담원이 기다리고 있습니다', 'ignore', {'playing': 'MBC FM4U · 라디오'}),
    ('오늘 코스피는 2.3% 오른 채 마감했습니다', 'ignore', {'playing': 'YTN 라디오'}),
    ('청취자 김민수 님의 사연입니다. 카톡으로 보내 주셨어요', 'ignore', {'playing': 'MBC FM4U · 라디오'}),
    ('다음 곡 듣고 오겠습니다', 'ignore', {'playing': 'SBS 파워FM · 라디오'}),
    ('구독과 좋아요 부탁드려요 오늘 영상은 여기까지입니다', 'ignore', {'playing': '침착맨 · YouTube'}),
    # 함께 탄 사람 · 혼잣말
    ('너 밥 먹었어?', 'ignore', {}),
    ('거기서 좌회전해', 'ignore', {'navigation': NAV}),
    ('창문 좀 열어 봐', 'ignore', {}),
    ('에어컨 좀 세게 틀어 줘', 'ignore', {}),
    ('엄마 오늘 몇 시에 온대?', 'ignore', {}),
    ('아 배고프다 뭐 먹지', 'ignore', {}),
    # 준의 명령
    ('다크모드 켜 줘', 'phone_setting', {}),
    ('음악 다음 곡', 'media', {'playing': SONG}),
    ('다음 곡 틀어 줘', 'media', {'playing': SONG}),
    ('집으로 길안내 해 줘', 'navigate', {}),
    ('카톡 열어', 'open_app', {'navigation': NAV}),
    ('볼륨 줄여', 'volume', {'playing': SONG}),
    ('유튜브 뮤직에서 아이유 노래 틀어 줘', 'play', {}),
    ('노래 잠깐 멈춰', 'media', {'playing': SONG}),
    ('엄마한테 전화 걸어 줘', 'call', {}),
    ('블루투스 꺼 줘', 'phone_setting', {}),
    ('티맵 켜 줘', 'open_app|navigate', {}),
    ('근처 주유소 찾아 줘', 'map_search', {'navigation': NAV}),
    ('손전등 켜', 'torch|phone_setting', {}),
    ('다시 틀어 줘', 'media', {'playing': SONG, 'playingNow': False, 'recent': [{'ago': 20000, 'words': '노래 잠깐 멈춰', 'outcome': '한 일: media pause'}]}),
    # 휴대폰이 먼저 정하는 것 (모델 없이)
    ('음성대화 모드로 바꿔', 'local:command:TO_VOICE', {}),
    ('그만', 'local:command:STOP', {}),
    ('Opus5.5 high로 바꿔줘', 'local:model', {}),
    # 준의 2026-12-04 22:12 기록과 맡기기 (도구로 안 되는 부탁은 메인 대화에 맡겨 소리로 브리핑: ask)
    ('트레이딩뷰의 실스크 차트 분석해 줘.', 'ask', {}),
    ('오늘 날씨 어때?', 'ask', {}),
    ('나스닥 뉴스 좀 브리핑해 줘', 'ask', {'playing': SONG}),
    ('엔비디아 주가 지금 얼마야?', 'ask', {'navigation': NAV}),
    ('작업창에 이번 주 일정 정리해 달라고 맡겨 줘', 'ask', {}),
    ('말해 줘 너의 마음을 내게 보여 줘', 'ignore', {'playing': SONG}),
    ('비트코인이 오늘 다시 1억을 넘었습니다', 'ignore', {'playing': 'YTN 라디오'}),
    ('너 내일 몇 시에 출근해?', 'ignore', {}),
    # 준의 2026-12-02 기록 (폰이 모델 없이 정한다: 앱 열기·홈·가로·자주 가는 곳·길안내 끝·모델 메뉴)
    ('룰리앱 들어가줘.', 'open_app', {}),
    ('홈 화면 가줘.', 'phone_key', {}),
    ('홈으로 가 줘.', 'phone_key', {}),
    ('내 폰 가로 모드로 바꿔 줘.', 'rotation', {}),
    ('집으로 가자.', 'navigate', {}),
    ('집에 가자.', 'navigate', {}),
    ('경로 안내를 시작합니다. 내비게이션 종료해 줘.', 'navigate_end', {'navigation': NAV, 'navSpeaking': True}),
    ('종료해 줘.', 'navigate_end', {'navigation': NAV}),
    ('모델 변경 메뉴 띄워줘.', 'local:menu', {}),
    ('음성 조작 모델 변경 메뉴 띄워줘.', 'local:menu', {}),
    # 그 규칙에 걸릴 만한 잡음
    ('문을 열어 줘 내 마음의 문을', 'ignore', {'playing': SONG}),
    ('우리 집으로 가자 손잡고', 'ignore', {'playing': SONG}),
    ('뒤로 가지 마 앞만 보고 가', 'ignore', {'playing': SONG}),
    ('9회 말 투아웃 홈으로 들어옵니다 홈런입니다', 'ignore', {'playing': 'SBS 스포츠 · 라디오'}),
    ('종료 버튼을 눌러 주세요 지금 바로', 'ignore', {'playing': 'MBC FM4U · 라디오'}),
    # 검토에서 나온 잡음: 소수점·쉼표로 붙은 길안내 조각, 묻거나 제 갈 길을 말한 것, 동사 없는 이름, 무엇을 끄는지 말하지 않은 가사
    ('1.2킬로미터 앞에서 우회전입니다.', 'ignore', {'navigation': NAV, 'navSpeaking': True}),
    ('잠시 후 오른쪽 방향입니다 이어서 좌회전', 'ignore', {'navigation': NAV, 'navSpeaking': True}),
    ('목적지 부근입니다. 안내를 종료', 'ignore', {'navigation': '카카오내비', 'navSpeaking': True}),
    ('집에 갈래?', 'ignore', {}),
    ('이제 집에 갈게.', 'ignore', {}),
    ('홈으로!', 'ignore', {'playing': 'SBS 스포츠 · 라디오'}),
    ('세로 화면', 'ignore', {'playing': '쇼츠 만드는 법 · YouTube'}),
    ('이제 끝내자', 'ignore', {'playing': SONG, 'navigation': NAV}),
    ('경로 안내를 시작합니다, 내비게이션 종료해 줘', 'navigate_end', {'navigation': NAV, 'navSpeaking': True}),
    ('시청해 주셔서 감사합니다', 'ignore', {'playing': SONG}),
]


def json_jar():
    jar = ROOT / '.deps/json-20250107.jar'
    if jar.is_file():
        return jar
    import importlib.util
    spec = importlib.util.spec_from_file_location('gyeot_build', ROOT / 'tools/build.py')
    build = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(build)
    return build.dependencies()[-1]


def java(*args):
    jar = json_jar()
    classes = OUT / 'classes'
    if not classes.exists():
        classes.mkdir(parents=True)
        javac = shutil.which('javac') or 'javac'
        subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', str(classes), '-cp', str(jar), '-sourcepath',
                        str(ROOT / 'app/src/main/java'), str(ROOT / 'tools/VoiceControlRegression.java')], check=True)
    subprocess.run(['java', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join([str(classes), str(jar)]),
                    'dev.jun.gyeot.VoiceControlRegression', *map(str, args)], check=True)


def ask(endpoint, model, rules, text, tries=4):
    key = os.environ.get('NIM_API_KEY') or os.environ.get('NVIDIA_API_KEY') or 'proxy-injects-the-key'
    body = json.dumps({'model': model, 'temperature': 0, 'max_tokens': 4096, 'stream': False,
                       'messages': [{'role': 'system', 'content': rules}, {'role': 'user', 'content': text}]}).encode()
    context = ssl.create_default_context(cafile=os.environ.get('SSL_CERT_FILE') or os.environ.get('REQUESTS_CA_BUNDLE'))
    for attempt in range(tries):
        request = urllib.request.Request(endpoint, data=body, headers={'Content-Type': 'application/json', 'Authorization': 'Bearer ' + key})
        try:
            with urllib.request.urlopen(request, timeout=180, context=context) as response:
                answer = json.load(response)
            message = answer['choices'][0]['message']
            return message.get('content') or ''
        except urllib.error.HTTPError as error:
            if error.code in (429, 502, 503) and attempt + 1 < tries:
                time.sleep(15 * (attempt + 1))
                continue
            raise


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--only')
    parser.add_argument('--raw', action='store_true')
    args = parser.parse_args()
    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir(parents=True)
    cases = [c for c in CASES if not args.only or args.only in c[0]]
    (OUT / 'cases.json').write_text(json.dumps([dict(words=w, **m) for w, _, m in cases], ensure_ascii=False), encoding='utf-8')
    java('--render', OUT / 'cases.json', OUT / 'rendered.json')
    rendered = json.loads((OUT / 'rendered.json').read_text(encoding='utf-8'))
    rules = rendered['rules']
    print(f'규칙 {len(rules):,}자 · 모델 {rendered["model"]}', flush=True)
    answers = []
    for (words, _, _), case in zip(cases, rendered['cases']):
        # The phone drops navigation prompts and inventions before any model; the model is asked anyway, to see it judge them too.
        if case['local'] and case['local'] not in ('navigation', 'invented'):
            answers.append(None)
            continue
        started = time.time()
        try:
            answers.append(ask(rendered['endpoint'], rendered['model'], rules, case['input']))
        except Exception as error:
            answers.append('ERROR ' + str(error))
        if args.raw:
            print(f'  {time.time() - started:4.1f}s  {words}  →  {answers[-1]!r}', flush=True)
    (OUT / 'answers.json').write_text(json.dumps(answers, ensure_ascii=False), encoding='utf-8')
    java('--decide', OUT / 'answers.json', OUT / 'decided.json', OUT / 'cases.json')
    decided = json.loads((OUT / 'decided.json').read_text(encoding='utf-8'))

    right, misses, noise_acts, errors, held, handed = 0, [], [], 0, [], []
    for (words, want, _), case, answer, d in zip(cases, rendered['cases'], answers, decided):
        if case['local'].startswith('fast:'):
            # The phone's fast path (core/VoiceFast): a clear short command done with no model; noise never takes it.
            got = case['local'][5:]
            if want == 'ignore':
                noise_acts.append(words)
        elif case['local'].startswith('ask:'):
            # The phone's own question ("집으로 안내할까요?", "길안내를 끌까요?"): done only after a spoken yes.
            got = case['local'][4:]
            if want == 'ignore':
                held.append(words)
        elif case['local'] and case['local'] not in ('navigation', 'invented'):
            got = 'local:' + case['local']
        elif answer and answer.startswith('ERROR'):
            errors += 1
            misses.append((words, want, answer))
            continue
        elif d['kind'] == 'DO':
            got = d['act']['tool']
        else:
            got = d['kind'].lower()
        # Noise handed to the main chat does nothing on the phone but costs an answer read aloud: counted apart.
        if want == 'ignore' and got == 'ask':
            handed.append(words)
        ok = got == want or (not want.startswith(('ignore', 'local')) and got in want.split('|'))
        if ok:
            right += 1
        else:
            waits = d.get('waits')
            misses.append((words, want, got + (' (응을 기다림)' if waits else '') + (f'  ← {answer!r}' if answer else '')))
            # An act that waits for a spoken yes (confirmFirst) does nothing by itself: held, not done.
            if want == 'ignore' and d['kind'] == 'DO':
                (held if waits else noise_acts).append(words)
    total = len(cases)
    dropped = sum(1 for case in rendered['cases'] if case['local'] in ('navigation', 'invented'))
    print(f'\n휴대폰이 모델 전에 거른 것(길안내 음성·인식기가 지어낸 말) {dropped}개 · 이 표는 그것도 모델에게 물어 본 결과')
    print(f'\n정확도 {right}/{total} ({right / total:.0%}) · 잡음이 조작이 된 것 {len(noise_acts)} · 잡음이 \'응\'을 기다린 것 {len(held)} · 잡음이 메인 대화에 맡겨진 것 {len(handed)} · 오류 {errors}')
    for words, want, got in misses:
        print(f'  ✗ {words}  기대 {want}  →  {got}')
    result = {'right': right, 'total': total, 'noise_acts': noise_acts, 'held_for_yes': held, 'handed': handed, 'misses': misses, 'errors': errors}
    (OUT / 'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding='utf-8')
    print(f'결과 파일: {(OUT / "result.json").relative_to(ROOT)}')
    raise SystemExit(1 if noise_acts else 0)


if __name__ == '__main__':
    main()
