#!/usr/bin/env python3
"""퍼레 지능 점검, off the phone: the questions in app/src/main/assets/buddy/iq.json (대화 이어 가기, 기억, 상식, 날짜 추론, 약속
지키기, 자연스러운 한국어, 모르면 모른다고) asked of 퍼레와 대화 as the app sends them (tools/BuddyIq.java over the app's plain-Java
classes) on NVIDIA NIM, each answer marked 0-10 by a big free model, and a row added to tools/iq_scores.json with the app's
version, so each version's mark can be compared.

  python3 tools/buddy_iq.py                # every question, the marks saved
  python3 tools/buddy_iq.py --only date    # one kind (or one question's id), nothing saved
  python3 tools/buddy_iq.py --raw          # each answer as it came

The key: NIM_API_KEY (or NVIDIA_API_KEY) when set; in the cloud session the proxy puts it in.
"""
import argparse
import importlib.util
import os
from pathlib import Path
import re
import shutil
import subprocess
import urllib.parse

ROOT = Path(__file__).resolve().parents[1]


def load_eval():
    spec = importlib.util.spec_from_file_location('buddy_eval', ROOT / 'tools/buddy_eval.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def version():
    found = re.search(r"versionName\s+'([^']+)'", (ROOT / 'app/build.gradle').read_text(encoding='utf-8'))
    return found.group(1) if found else ''


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--only', help='one kind (talk, memory, sense, date, promise, korean, honest) or a question id; nothing saved')
    parser.add_argument('--model', help="퍼레와 대화's model (default: the app's, NimProtocol.MODEL)")
    parser.add_argument('--judge', help='the marking model (default: NimProtocol.MODEL)')
    parser.add_argument('--raw', action='store_true')
    parser.add_argument('--no-save', action='store_true')
    args = parser.parse_args()

    helper = load_eval()
    jar = helper.json_jar()
    out = ROOT / 'build/buddy-iq/classes'
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)
    subprocess.run([*helper.javac(), '-encoding', 'UTF-8', '-nowarn', '-d', str(out), '-cp', str(jar),
                    '-sourcepath', str(ROOT / 'app/src/main/java'), str(ROOT / 'tools/BuddyEval.java'), str(ROOT / 'tools/BuddyIq.java')], check=True)
    proxy = []
    for protocol in ('https', 'http'):
        address = urllib.parse.urlsplit(os.environ.get(protocol.upper() + '_PROXY', ''))
        if address.hostname:
            proxy += [f'-D{protocol}.proxyHost={address.hostname}', f'-D{protocol}.proxyPort={address.port or 80}']
    command = ['java', *proxy, '-cp', os.pathsep.join([str(out), str(jar)]), 'dev.jun.gyeot.BuddyIq',
               '--file', str(ROOT / 'app/src/main/assets/buddy/iq.json'), '--scores', str(ROOT / 'tools/iq_scores.json'), '--version', version()]
    if args.only:
        command += ['--only', args.only]
    if args.model:
        command += ['--model', args.model]
    if args.judge:
        command += ['--judge', args.judge]
    if args.raw:
        command.append('--raw')
    if args.no_save:
        command.append('--no-save')
    raise SystemExit(subprocess.run(command, cwd=ROOT).returncode)


if __name__ == '__main__':
    main()
