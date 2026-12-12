#!/usr/bin/env python3
"""Build a signed personal-test APK with JDK 17; downloads Google's official SDK tools.

No API key is required or embedded. The pinned Gradle builder packages GeckoView and its dependencies.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path(os.environ.get('GYEOT_BUILD_CACHE', ROOT / '.cache')).resolve()
DEPS = ROOT / '.deps'
BUILD = ROOT / 'build'
# Maven Central answers on both hosts; the second is tried when the first refuses or rate-limits.
MAVEN_MIRRORS = ('https://repo1.maven.org/maven2', 'https://repo.maven.apache.org/maven2', 'https://maven-central.storage-download.googleapis.com/maven2')


def gradle_config():
    """app/build.gradle is the single source for version and SDK levels."""
    text = (ROOT / 'app/build.gradle').read_text()
    def field(name, pattern):
        match = re.search(name + r"\s+" + pattern, text)
        if not match:
            raise ValueError('app/build.gradle is missing ' + name)
        return match.group(1)
    return {
        'versionName': field('versionName', r"'([^']+)'"),
        'versionCode': field('versionCode', r'(\d+)'),
        'minSdk': field('minSdk', r'(\d+)'),
        'targetSdk': field('targetSdk', r'(\d+)'),
    }


def fetch(url, output):
    with urllib.request.urlopen(url, timeout=60) as response:
        shutil.copyfileobj(response, output)


def retry_wait(error, round_):
    """Seconds to wait before the next round of downloads: the server's Retry-After when it gives one, else a growing wait."""
    asked = getattr(error, 'headers', None)
    asked = asked.get('Retry-After') if asked is not None else None
    if asked and str(asked).strip().isdigit():
        return max(1, min(120, int(str(asked).strip())))
    return min(60, 5 * 3 ** round_)


def download(url, destination, checksum=None, algorithm='sha256', mirrors=None):
    destination.parent.mkdir(parents=True, exist_ok=True)
    if destination.exists() and (not checksum or hashlib.new(algorithm, destination.read_bytes()).hexdigest() == checksum):
        return destination
    partial = destination.with_suffix(destination.suffix + '.partial')
    print('Downloading', url.rsplit('/', 1)[-1], flush=True)
    candidates = [url] if not mirrors else [base + url for base in mirrors]
    # Rate limits (429) and network hiccups are transient: cycle through the mirrors with a growing wait (5s, 15s, 45s,
    # then a minute), or as long as the server asks for, up to two minutes.
    attempts = [(round_, candidate) for round_ in range(5) for candidate in candidates]
    for index, (round_, candidate) in enumerate(attempts):
        try:
            with partial.open('wb') as output:
                fetch(candidate, output)
            break
        except OSError as error:
            if index == len(attempts) - 1:
                raise
            print('  retrying after:', error, flush=True)
            if candidate == candidates[-1]:
                time.sleep(retry_wait(error, round_))
    if checksum and hashlib.new(algorithm, partial.read_bytes()).hexdigest() != checksum:
        partial.unlink()
        raise ValueError('Dependency checksum mismatch: ' + destination.name)
    partial.replace(destination)
    return destination


def sdk():
    android = CACHE / 'platforms/android-35/android.jar'
    tools = CACHE / 'build-tools/35.0.0'
    if android.exists() and (tools / 'aapt2').exists() and (tools / 'lib/d8.jar').exists():
        return android, tools
    manifest = ET.fromstring(urllib.request.urlopen('https://dl.google.com/android/repository/repository2-1.xml', timeout=30).read())
    for package in manifest:
        name = package.attrib.get('path')
        if name not in ('platforms;android-35', 'build-tools;35.0.0'):
            continue
        target = CACHE / name.replace(';', '/')
        expected = target / ('android.jar' if name.startswith('platforms') else 'aapt2')
        if expected.exists():
            continue
        for archive in package.iter():
            if archive.tag.rsplit('}', 1)[-1] != 'archive':
                continue
            fields = {x.tag.rsplit('}', 1)[-1]: (x.text or '').strip() for x in archive.iter()}
            if fields.get('host-os', 'linux') != 'linux' or not fields.get('url'):
                continue
            zipped = download('https://dl.google.com/android/repository/' + fields['url'], CACHE / fields['url'], fields.get('checksum'), 'sha1')
            staging = CACHE / ('unpack-' + name.replace(';', '-'))
            staging.mkdir(parents=True, exist_ok=True)
            with zipfile.ZipFile(zipped) as source:
                for item in source.infolist():
                    resolved = (staging / item.filename).resolve()
                    if not resolved.is_relative_to(staging):
                        raise ValueError('Unexpected SDK archive path')
                    source.extract(item, staging)
                    if item.external_attr >> 16:
                        resolved.chmod((item.external_attr >> 16) & 0o777)
            candidates = list(staging.rglob(expected.name))
            if not candidates:
                raise ValueError('SDK archive is missing ' + expected.name)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.move(str(candidates[0].parent), str(target))
            shutil.rmtree(staging, ignore_errors=True)
            break
    return CACHE / 'platforms/android-35/android.jar', CACHE / 'build-tools/35.0.0'


def dependencies():
    entries = [
        ('org/java-websocket/Java-WebSocket/1.6.0', 'Java-WebSocket-1.6.0.jar'),
        ('org/slf4j/slf4j-api/2.0.17', 'slf4j-api-2.0.17.jar'),
        ('org/slf4j/slf4j-nop/2.0.17', 'slf4j-nop-2.0.17.jar'),
        ('org/json/json/20250107', 'json-20250107.jar'),
    ]
    lock = json.loads((ROOT / 'tools/dependency-lock.json').read_text()) if (ROOT / 'tools/dependency-lock.json').exists() else {}
    jars = []
    for path, filename in entries:
        relative = f'/{path}/{filename}'
        # Maven's published digest accompanies each exact-version artifact.
        if filename in lock:
            jars.append(download(relative, DEPS / filename, lock[filename], 'sha256', MAVEN_MIRRORS))
        else:
            checksum = urllib.request.urlopen(MAVEN_MIRRORS[0] + relative + '.sha1', timeout=30).read().decode().strip().split()[0]
            jars.append(download(relative, DEPS / filename, checksum, 'sha1', MAVEN_MIRRORS))
    return jars


# 빠른 출시(준, 2026-12-11: "테스트 좀 그만하자"): GYEOT_FAST=1이면 회귀 검사(java -ea …Regression·Tests·Sample)는 돌리지 않고
# 컴파일만 한다. 소스가 컴파일되는지, 정적 검사(check_*), 서명·debuggable·버전 검증은 그대로. 손으로 돌리면 전처럼 다 돈다.
FAST = os.environ.get('GYEOT_FAST') == '1'


def run(command):
    if FAST and len(command) > 1 and str(command[0]) == 'java' and str(command[1]) == '-ea':
        return
    subprocess.run([str(x) for x in command], cwd=ROOT, check=True)


def javac(args):
    executable = shutil.which('javac')
    if executable:
        run([executable, *args])
    else:
        run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', *args])


def test_board(json_jar):
    output = BUILD / 'board-checks'
    output.mkdir(parents=True, exist_ok=True)
    core = ROOT / 'app/src/main/java/dev/jun/gyeot/core'
    sources = [*sorted(core.glob('Board*.java')), core / 'Jsons.java']
    javac(['-encoding', 'UTF-8', '-d', output, '-cp', json_jar, *sources, ROOT / 'tools/BoardRegression.java'])
    run(['java', '-ea', '-cp', os.pathsep.join(map(str, (output, json_jar, ROOT / 'app/src/main/resources'))), 'dev.jun.gyeot.core.BoardRegression'])


def test(jars):
    output = BUILD / 'tests'; output.mkdir(parents=True, exist_ok=True)
    sources = list((ROOT / 'app/src/main/java/dev/jun/gyeot/core').glob('*.java')) + [ROOT / 'app/src/main/java/dev/jun/gyeot/BrowserDecisionEvidence.java', ROOT / 'app/src/main/java/dev/jun/gyeot/GeminiSession.java', ROOT / 'app/src/main/java/dev/jun/gyeot/TranslationSession.java', ROOT / 'app/src/main/java/dev/jun/gyeot/ApkDelta.java', ROOT / 'app/src/main/java/dev/jun/gyeot/GeminiAudioClient.java'] + list((ROOT / 'tests').glob('*.java'))
    json_jar = jars[-1]
    classpath = os.pathsep.join(map(str, jars))
    javac(['-encoding', 'UTF-8', '-d', output, '-cp', classpath, *sources])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.CoreTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MainChatContextTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MainRequestTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MainAttachmentsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.NaverPlacesTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WakeWordTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.UsageTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MainSearchTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MemoryBackupTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MemoryEverywhereTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.RichBlocksTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ProfilePictureTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ChatImagesTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MainStreamingTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MediaPathsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MediaToolsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.VideoEditTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BotAvatarTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AvatarCharacterTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AvatarSpecTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AvatarMoodTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ProfileMotionTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GoogleDriveTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ConnectionIdentityTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkSchedulesTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkBudgetTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserCompletionEvidenceTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.BrowserDecisionEvidenceTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AutomationGateTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.DecisionPhoneTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AndroidRegexTests', str(ROOT / 'app/src/main/java/dev/jun/gyeot/core')])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkAuthorityTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneDecisionRiskTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'VoiceBrowserRequestTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneDecisionEvidenceTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneCompletionTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneDispatchGuardTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserReadNavigationTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.FileOrganizationPlanTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserJobsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserArtifactPolicyTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserWorkJobsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.GeminiAudioCancellationTests'])
    run(['sh', str(ROOT / 'tests/browser-work/run.sh')])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserPersistenceTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserConversationTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserDraftsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserTaskContextTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.BrowserPromptsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GenerationPoolTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.SessionTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.TranslationTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.ApkDeltaTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.DeltaUpdateTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ScreenConversationTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.VoiceNetworkTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.SpeechTextTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.VoiceTextAnswerTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GreetingTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ConnectedVoiceTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.VoiceWorkTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.DiagnosticsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.VoiceLatencyTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.VoiceToolLogTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.OpenAiTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.CodexImagesTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AppNavigationTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.DeviceActionsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.CalendarQueryTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PagesTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneRiskTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WakeRestTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.VoiceRouteTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AppImagesTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AppGalleryTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GrokVideoTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GrokWorkTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.McpOAuthTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.NimTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ModelIdsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AppVideosTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkPlansTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneProtocolTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneSpeedTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.AdaptiveUiTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.PhoneSocketTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ReasoningTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GptSpeedTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.ClaudeTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.GitHubReposTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.SettingsIndexTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkInstructionsTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkCheckpointTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.MergeTaskTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.WorkQueueTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'dev.jun.gyeot.core.TeamTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'WorkRunStateTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'WorkRoomPoolTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'WorkRoomStateTests'])
    run(['java', '-ea', '-cp', str(output) + os.pathsep + classpath, 'RequestAbortTests'])
    # The real work client against host-only account/network boundaries, kept out of the Android source set.
    flow_output = BUILD / 'work-client-tests'; flow_output.mkdir(parents=True, exist_ok=True)
    flow_sources = [ROOT / 'app/src/main/java/dev/jun/gyeot/WorkTools.java', ROOT / 'app/src/main/java/dev/jun/gyeot/WorkLedger.java', ROOT / 'app/src/main/java/dev/jun/gyeot/WorkClient.java', ROOT / 'app/src/main/java/dev/jun/gyeot/GrokWorkClient.java', ROOT / 'app/src/main/java/dev/jun/gyeot/NimClient.java', ROOT / 'app/src/main/java/dev/jun/gyeot/NimAccount.java', ROOT / 'app/src/main/java/dev/jun/gyeot/GitHubRunner.java', ROOT / 'app/src/main/java/dev/jun/gyeot/TeamRepository.java', *sorted((ROOT / 'tests/work-client').glob('*.java'))]
    flow_sources.append(ROOT / 'app/src/main/java/dev/jun/gyeot/TeamChanges.java')
    flow_sources.append(ROOT / 'app/src/main/java/dev/jun/gyeot/TeamTools.java')
    flow_classpath = str(output) + os.pathsep + classpath
    javac(['-encoding', 'UTF-8', '-d', flow_output, '-cp', flow_classpath, *flow_sources])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.WorkClientFlowTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.WorkSteeringFlowTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.GitHubRunnerTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.WorkLedgerJournalTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.GrokWorkClientTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.NimClientTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.WorkMemoryPrefixTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.NimAccountTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.TeamClientTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.TeamChangesTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.TeamRunnerFlowTests'])
    run(['java', '-ea', '-cp', str(flow_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.TeamDiagnosticsTests'])
    # Other providers use the same merge continuation contract, against isolated offline boundaries.
    provider_output = BUILD / 'provider-merge-tests'; provider_output.mkdir(parents=True, exist_ok=True)
    provider_sources = [ROOT / 'app/src/main/java/dev/jun/gyeot/WorkTools.java', ROOT / 'app/src/main/java/dev/jun/gyeot/ClaudeClient.java', ROOT / 'app/src/main/java/dev/jun/gyeot/GeminiWorkClient.java', ROOT / 'app/src/main/java/dev/jun/gyeot/NimClient.java', *sorted((ROOT / 'tests/provider-merge').glob('*.java'))]
    javac(['-encoding', 'UTF-8', '-d', provider_output, '-cp', flow_classpath, *provider_sources])
    run(['java', '-ea', '-cp', str(provider_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.ProviderMergeTests'])
    run(['java', '-ea', '-cp', str(provider_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.WorkMemoryPrefixProviderTests'])
    run(['java', '-ea', '-cp', str(provider_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.ClaudeInterruptTests'])
    run(['java', '-ea', '-cp', str(provider_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.ClaudeOutputsTests'])
    # The real browser planner loop, with host-only page/model boundaries in its own classpath.
    browser_output = BUILD / 'browser-agent-tests'; browser_output.mkdir(parents=True, exist_ok=True)
    browser_sources = [ROOT / 'app/src/main/java/dev/jun/gyeot/BrowserModels.java', ROOT / 'app/src/main/java/dev/jun/gyeot/BrowserAgent.java', *sorted((ROOT / 'tests/browser-agent').glob('*.java'))]
    javac(['-encoding', 'UTF-8', '-d', browser_output, '-cp', flow_classpath, *browser_sources])
    run(['java', '-ea', '-cp', str(browser_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.BrowserAgentFlowTests'])
    run(['java', '-ea', '-cp', str(browser_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.BrowserPlannerPreferencesTests'])
    run(['java', '-ea', '-cp', str(browser_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.BrowserGateFlowTests'])
    run(['java', '-ea', '-cp', str(browser_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.BrowserDecisionFlowTests'])
    run(['java', '-ea', '-cp', str(browser_output) + os.pathsep + flow_classpath, 'dev.jun.gyeot.BrowserLiveTurnTests'])
    # The real browser startup/navigation loop, without native Gecko or Android device timing claims.
    engine_output = BUILD / 'browser-engine-tests'; engine_output.mkdir(parents=True, exist_ok=True)
    engine_sources = [ROOT / 'app/src/main/java/dev/jun/gyeot/BrowserEngine.java', ROOT / 'app/src/main/java/dev/jun/gyeot/BrowserRuntime.java', *sorted((ROOT / 'tests/browser-engine').rglob('*.java'))]
    javac(['-encoding', 'UTF-8', '-d', engine_output, '-cp', str(output) + os.pathsep + classpath, *engine_sources])
    run(['java', '-ea', '-cp', str(engine_output) + os.pathsep + str(output) + os.pathsep + classpath, 'dev.jun.gyeot.BrowserEngineFlowTests'])
    run(['java', '-ea', '-cp', str(engine_output) + os.pathsep + str(output) + os.pathsep + classpath, 'dev.jun.gyeot.BrowserReturnHistoryTests'])
    subprocess.run([sys.executable, str(ROOT / 'tests/browser-engine/service-flow/run.py')], cwd=ROOT, check=True)
    for suite in ('file-explorer', 'file-search', 'music-download', 'dictation'):
        subprocess.run(['sh', str(ROOT / 'tests' / suite / 'run.sh')], cwd=ROOT, env=dict(os.environ, JSON_JAR=str(json_jar)), check=True)


def composer_violations(root=ROOT):
    """Chat inputs without the one model line, or whose line opens a picker of the screen's own (see check_composers)."""
    java = root / 'app/src/main/java/dev/jun/gyeot'
    found = []
    for f in sorted(java.glob('*.java')):
        if f.name == 'Ui.java': continue
        code = java_code(f.read_text(encoding='utf-8'))
        if 'ui.sendButton(' not in code: continue
        if 'ModelLine.' not in code: found.append(f'{f.name}: no model line under its input (ModelLine.make/row/show)')
        elif 'new ModelPopover(' not in code: found.append(f'{f.name}: its model line opens a picker of its own, not the one model menu (new ModelPopover(...).show(line))')
    # The AI 브라우저's field and its model line are placed together by BrowserComposer.addTo, which the screen tests draw: a
    # screen adding the line itself can put a view between them or leave it out, and no test of the real screen would see it.
    for f in sorted(java.glob('*.java')):
        if f.name == 'BrowserComposer.java': continue
        code = java_code(f.read_text(encoding='utf-8'))
        if 'new BrowserComposer(' not in code: continue
        if re.search(r'addView\(\s*[\w.]*\b(?:modelRow|modelLine)\b', code) or '.addTo(' not in code:
            found.append(f'{f.name}: places the browser composer\'s model line itself (use BrowserComposer.addTo: the field, then its line right under it)')
    launcher = (root / 'app/src/main/assets/decor/launcher.html').read_text(encoding='utf-8')
    if 'id="chatModel"' not in launcher: found.append('launcher.html (퍼레와 대화 #chatModel)')
    return found


def check_composers():
    """Every chat's input has its model line under it, the one ModelLine (준: "새로 대화창 만들거나 입력창 만들면 같은문제가
    반복돼"), and a tap on it opens the one model menu, ModelPopover (준: "Ai브라우저에 안티그래비티 모델 선택이 안돼 그리고 모델
    선택 ui가 너무 불편해 다른 대화창이랑 똑같이 수정": the AI 브라우저's line opened a sheet of its own, BrowserModelUi, with six
    AI pills and no Antigravity). A screen with a send button (Ui.sendButton) that does not use both fails here, before anything
    is built. 퍼레와 대화 is a web page (launcher.html): it keeps its own #chatModel line in the same look."""
    found = composer_violations()
    if found:
        raise SystemExit('A chat input without the one model line and menu (ModelLine under the field, ModelPopover on a tap): ' + '; '.join(found))
    print('Model line and model menu under every chat input: ok')


def front_agent_violations(root=ROOT):
    """Chat inputs an agent cannot reach: a screen with a send button (ui.sendButton) or the AI 브라우저's composer that does not
    put itself in FrontAgent (see check_front_agents)."""
    java = root / 'app/src/main/java/dev/jun/gyeot'
    found = []
    for f in sorted(java.glob('*.java')):
        if f.name in ('Ui.java', 'BrowserComposer.java', 'FrontAgent.java'): continue
        code = java_code(f.read_text(encoding='utf-8'))
        if ('ui.sendButton(' in code or 'new BrowserComposer(' in code) and 'FrontAgent.put(' not in code:
            found.append(f'{f.name}: its chat input is not in FrontAgent (FrontAgent.put(activity, name, field, send, busy, stop))')
    return found


def check_front_agents():
    """Every chat input is reachable by the agents (준: "Ai브라우저 화면을 띄운상태인데 음성조작으로 브라우저 자유자재 조작이 안돼",
    "모든 기능이 에이전트가 사용하기 쉽게 유기적으로 에이전트 친화적인 환경을 조성해줘"): 음성조작 gives the words to the screen
    in front through FrontAgent, so a new chat screen that does not put its field there would be one the agents cannot use."""
    found = front_agent_violations()
    if found:
        raise SystemExit('A chat input the agents cannot reach: ' + '; '.join(found))
    print('Every chat input reachable by the agents (FrontAgent): ok')


def java_code(text):
    """Java source with its comments taken out, lines kept (string and char literals kept, so "https://" or "*/*" do not start one)."""
    out, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        if text.startswith('"""', i):
            j = text.find('"""', i + 3); j = n if j < 0 else j + 3; out.append(text[i:j]); i = j
        elif c in '"\'':
            j = i + 1
            while j < n and text[j] != c and text[j] != '\n': j += 2 if text[j] == '\\' else 1
            out.append(text[i:j + 1]); i = j + 1
        elif text.startswith('//', i):
            j = text.find('\n', i); i = n if j < 0 else j
        elif text.startswith('/*', i):
            j = text.find('*/', i + 2); j = n if j < 0 else j + 2; out.append(' ' + '\n' * text.count('\n', i, j)); i = j
        else:
            out.append(c); i += 1
    return ''.join(out)


POPUP_RULES = [
    (re.compile(r'\.set(Items|SingleChoiceItems|MultiChoiceItems)\(|Ui\.dialog\([^;]*?\.setAdapter\('), 'an AlertDialog list (use ui.menu(title)…show(anchor): Ui.Menu)'),
    (re.compile(r'\b(PopupMenu|ListPopupWindow)\b'), "Android's PopupMenu/ListPopupWindow (use Ui.Menu)"),
    (re.compile(r'new\s+(android\.app\.)?AlertDialog\.Builder\s*\(|extends\s+(android\.app\.)?AlertDialog\.Builder\b'), 'an AlertDialog built past Ui.dialog (its window is not 320dp, so a Fold shows a sliver or a slab)'),
]


def popup_violations(root=ROOT):
    """Menus the old way: AlertDialog lists, Android's PopupMenu, AlertDialogs not built by Ui.dialog, dialog margins by window width."""
    found = []
    for f in sorted((root / 'app/src/main/java').rglob('*.java')):
        code = java_code(f.read_text(encoding='utf-8'))
        for pattern, what in POPUP_RULES:
            if f.name == 'Ui.java' and 'Ui.dialog' in what: continue
            for m in pattern.finditer(code):
                found.append(f'{f.relative_to(root)}:{code.count(chr(10), 0, m.start()) + 1}: {what}')
    for f in sorted((root / 'app/src/main/res').glob('drawable-*w*dp*/dialog_soft.xml')):
        found.append(f'{f.relative_to(root)}: dialog margins by window width (Android measures a dialog at 320dp or 580dp, not the window: a 100dp card on a Fold)')
    return found


def command_violations(root=ROOT):
    """Command lines that carry a file's whole text as one argument ("$(cat …)"): Linux refuses an argument over 128 KiB
    ("Argument list too long"), so a long prompt never reaches the program. The AI 브라우저's Antigravity step went to agy as
    -p "$(cat file)": a long page with the last pages and the request passed that from the second step on. A prompt goes on
    the program's input (AgyRunner: agy's stream-json)."""
    found = []
    for f in sorted((root / 'app/src/main/java').rglob('*.java')):
        code = java_code(f.read_text(encoding='utf-8'))
        for m in re.finditer(r'\$\(\s*cat\s', code):
            found.append(f'{f.relative_to(root)}:{code.count(chr(10), 0, m.start()) + 1}: a file\'s text as one command-line argument (send it on the program\'s input)')
    return found


def check_commands():
    """No command line carries a prompt or a page (see command_violations)."""
    found = command_violations()
    if found:
        raise SystemExit('A command line carrying a whole text as one argument (Linux stops it at 128 KiB):\n  ' + '\n  '.join(found))
    print('Prompts go on a program\'s input, not its command line: ok')
def check_release_build():
    """The APK the phone installs is never debuggable (데이터 탈취 방어): app/build.gradle's debug type, which it is built from,
    says debuggable false. The built APK is checked again after signing (build) and before publishing (verify_release_candidate)."""
    text = (ROOT / 'app/build.gradle').read_text()
    if not re.search(r'buildTypes\s*\{\s*debug\s*\{[^}]*\bdebuggable\s+false\b', text):
        raise SystemExit('app/build.gradle: the released APK is built from the debug type, which must say debuggable false '
                         '(buildTypes { debug { debuggable false } }): a debuggable APK lets USB debugging read every file and key.')


# Permissions the phone's install check reads as a phishing app's. 0.4.748 was refused on 준's Galaxy ("악성 앱으로 의심 · 피싱과
# 같은 범죄에 사용될 수 있으므로 설치할 수 없습니다 · 이 제한은 끌 수 없습니다"): its only manifest change from 0.4.744, which installed,
# was CALL_PHONE. With accessibility, notification access and drawing over other apps, placing calls, reading or sending text
# messages and the call log are what the voice-phishing apps on the police's list hold. Calls go through the dialer (DialCall).
INSTALL_BLOCKED = ('CALL_PHONE', 'ANSWER_PHONE_CALLS', 'PROCESS_OUTGOING_CALLS', 'READ_CALL_LOG', 'WRITE_CALL_LOG',
                   'READ_SMS', 'RECEIVE_SMS', 'SEND_SMS', 'RECEIVE_MMS', 'BIND_DEVICE_ADMIN', 'BIND_CALL_REDIRECTION_SERVICE',
                   'BIND_SCREENING_SERVICE', 'BIND_INCALL_SERVICE')


def check_install_block():
    """The APK installs on 준's phone: no permission the Galaxy's phishing-app check refuses (INSTALL_BLOCKED)."""
    text = (ROOT / 'app/src/main/AndroidManifest.xml').read_text()
    found = sorted({p for p in INSTALL_BLOCKED if re.search(r'android\.permission\.' + p + r'"', text)})
    if found:
        raise SystemExit('AndroidManifest.xml asks for ' + ', '.join(found) + ': the Galaxy refuses to install an app that also holds '
                         'accessibility and notification access with these ("악성 앱으로 의심", 0.4.748 with CALL_PHONE). Do it another '
                         'way (calls: the dialer and 폰 조작, core/DialCall).')
    print('No permission the install check refuses: ok')


# OpenRouter is for decisions only (준, 2026-12-09: "오픈라우터는 디시전 모델만 쓰는거 맞지", "다른거 써서 크레딧 소비하면안돼").
# The app calls three OpenRouter addresses: the public model list (GET, no key), the key's own answer (GET, no charge) and
# decisions (POST, the one that can cost credits). Chat, extractions or any other OpenRouter API would spend 준's credits.
OPENROUTER_CALLS = ('https://openrouter.ai/api/v1/models', 'https://openrouter.ai/api/v1/key', 'https://openrouter.ai/api/alpha/decisions')


def check_openrouter_calls():
    """No OpenRouter API but the model list, the key check and decisions (OPENROUTER_CALLS); POST only to decisions."""
    found = []
    for path in sorted((ROOT / 'app/src/main/java').rglob('*.java')):
        text = path.read_text(encoding='utf-8')
        rel = path.relative_to(ROOT)
        for url in re.findall(r'"(https://openrouter\.ai/api/[^"]*)"', text):
            if url not in OPENROUTER_CALLS:
                found.append(f'{rel}: calls {url}')
        if re.search(r'Http\.open\([^;]*(CHAT_PATH|EXTRACTIONS_PATH|/api/v1/chat|/api/alpha/extractions)', text):
            found.append(f'{rel}: opens OpenRouter chat or extractions')
        if path.name.startswith('OpenRouter'):
            for call in re.findall(r'Http\.open\(\s*"POST"\s*,\s*([^,]+),', text):
                if call.strip() != 'OpenRouterDecisions.ENDPOINT':
                    found.append(f'{rel}: POSTs to {call.strip()}')
    if found:
        raise SystemExit('OpenRouter is for decisions only (준: "다른거 써서 크레딧 소비하면안돼"):\n  ' + '\n  '.join(found))
    print('OpenRouter is called for decisions only: ok')


def check_popups():
    """The app's menus are one kind (준: "오류나는 팝업메뉴", "컴팩트하지 않은 팝업메뉴 및 버튼 여전히 존재"): a small card dropping from
    its button (Ui.Menu, Ui.popup on BrowserPopup: rows 42dp, about 300dp wide). On an unfolded Fold the 작업창 ⋯ menu, an
    AlertDialog list, came out 100dp wide in the middle of the screen, far from its ⋯, every item over 2 to 4 lines. A screen
    that makes a menu the old way fails here, before anything is built."""
    found = popup_violations()
    if found:
        raise SystemExit('A menu or dialog made the old way (CLAUDE.md, 화면은 컴팩트하게):\n  ' + '\n  '.join(found))
    print('Menus are Ui.Menu, dialogs Ui.dialog: ok')


EXTENSION = ROOT / 'app/src/main/assets/browser'
EXTENSION_LOCK = ROOT / 'tools/browser_extension.lock'


def extension_state():
    """The AI 브라우저's page bridge (assets/browser): its manifest version and a hash of everything else in it."""
    digest = hashlib.sha256()
    for f in sorted(p for p in EXTENSION.rglob('*') if p.is_file() and p.name != 'manifest.json'):
        digest.update(f.relative_to(EXTENSION).as_posix().encode() + b'\0' + f.read_bytes() + b'\0')
    version = json.loads((EXTENSION / 'manifest.json').read_text(encoding='utf-8'))['version']
    return version, digest.hexdigest()


def check_extension_version():
    """GeckoView keeps an installed built-in extension while its version is the same (ensureBuiltIn), so a change to
    content.js with no new manifest version never reaches the phone: the page zoom, the safety fixes and the lifted limits
    of 2026-11-28 (0.4.659 to 0.4.674) all stayed on 1.535 and the phones went on running the old bridge. The lock holds the
    version and the hash it was made for: changed files with the same version fail here."""
    version, digest = extension_state()
    lock = json.loads(EXTENSION_LOCK.read_text(encoding='utf-8')) if EXTENSION_LOCK.exists() else {}
    if digest != lock.get('sha256'):
        if version == lock.get('version'):
            raise SystemExit(f'assets/browser changed but its manifest version is still {version}: phones keep the old bridge. '
                             'Raise "version" in app/src/main/assets/browser/manifest.json, then run python3 tools/build.py --lock-extension.')
        raise SystemExit(f'assets/browser is at version {version}: run python3 tools/build.py --lock-extension to record it.')
    print(f'Browser bridge version {version} matches its files: ok')


def compile_app():
    """test() covers core classes only. This compiles MainActivity, Ui, BrowserActivity and every other Android source
    against the real SDK and GeckoView, so a screen code error fails the pull request check before merging instead of
    the release build after it. Nothing is packaged, signed or published."""
    sdk()
    import importlib.util
    spec = importlib.util.spec_from_file_location('browser_build', ROOT / 'tools/browser_build.py')
    browser_build = importlib.util.module_from_spec(spec); spec.loader.exec_module(browser_build)
    browser_build.compile_sources(ROOT, CACHE)


def test_work_repo_sessions(jars):
    """컴파일한 앱의 협업·병합 및 지속 추론 클래스를 검사한다. 실제 계정이나 네트워크를 사용하지 않는다."""
    compiled = ROOT / 'app' / 'build' / 'intermediates' / 'javac' / 'debug'
    found = [p.parents[3] for p in compiled.glob('**/dev/jun/gyeot/WorkRepoSessions.class')
             if (p.parent / 'GitHubRunner.class').is_file() and (p.parent / 'WorkTools.class').is_file()]
    if len(found) != 1:
        raise SystemExit('작업창 협업 검사용 앱 컴파일 결과를 하나로 확인하지 못했습니다: ' + str(found))
    output = BUILD / 'work-repo-session-checks'
    output.mkdir(parents=True, exist_ok=True)
    classpath = os.pathsep.join(map(str, (found[0], *jars)))
    javac(['-encoding', 'UTF-8', '-d', output, '-cp', classpath,
           ROOT / 'tools' / 'WorkRepoSessionsRegression.java',
           ROOT / 'tools' / 'WorkPersistentStreamRegression.java'])
    for regression in ('WorkRepoSessionsRegression', 'WorkPersistentStreamRegression'):
        run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', str(output) + os.pathsep + classpath,
             'dev.jun.gyeot.' + regression])


def build(android, tools, jars):
    config = gradle_config()
    import importlib.util
    spec = importlib.util.spec_from_file_location('browser_build', ROOT / 'tools/browser_build.py')
    browser_build = importlib.util.module_from_spec(spec); spec.loader.exec_module(browser_build)
    universal = browser_build.assemble(ROOT, CACHE)
    phone = browser_build.phone_apk(universal, BUILD / 'phone-unaligned.apk')
    aligned = BUILD / 'phone-aligned.apk'
    run([tools / 'zipalign', '-f', '4', phone, aligned])
    keystore = CACHE / 'gyeot-local-test.keystore'
    if not keystore.exists():
        java_path = Path(shutil.which('java')).resolve()
        keytool = java_path.parent / 'keytool'
        run([keytool, '-genkeypair', '-keystore', keystore, '-storepass', 'android', '-keypass', 'android', '-alias', 'gyeot-local-test', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=Gyeot Local Test,O=Personal Prototype,C=KR'])
        keystore.chmod(0o600)
    for suffix, source in (('', aligned), ('-universal', universal)):
        output = BUILD / f"gyeot-{config['versionName']}{suffix}-debug.apk"
        run(['java', '-jar', tools / 'lib/apksigner.jar', 'sign', '--ks', keystore, '--ks-key-alias', 'gyeot-local-test', '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', output, source])
        verify = subprocess.run([str(x) for x in ['java', '-jar', tools / 'lib/apksigner.jar', 'verify', '--verbose', '--print-certs', output]],
                                cwd=ROOT, check=True, capture_output=True, text=True)
        print(verify.stdout, end='', flush=True)
        expected = os.environ.get('GYEOT_SIGNING_CERT', '').strip().lower()
        if expected:
            found = re.findall(r'certificate SHA-256 digest: ([0-9a-f]{64})', verify.stdout)
            if found != [expected]:
                output.unlink()
                raise SystemExit(f'APK signed with {found or "no certificate"}, expected {expected}: refusing release.')
        if not suffix and output.stat().st_size > 512 * 1024 * 1024: raise SystemExit('Signed APK exceeds the updater size limit (512MiB)')
        badging = subprocess.run([str(x) for x in [tools / 'aapt2', 'dump', 'badging', output]], cwd=ROOT, check=True, capture_output=True, text=True).stdout
        print(badging, end='', flush=True)
        # 데이터 탈취 방어: never a debuggable APK (run-as copies every file, a debugger reads the keys).
        if re.search(r'^application-debuggable\s*$', badging, re.MULTILINE):
            output.unlink()
            raise SystemExit(f'{output.name} is debuggable: app/build.gradle must keep buildTypes debug {{ debuggable false }}. Refusing release.')
        print('APK:', output, flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--test-only', action='store_true')
    # With --test-only, also compile the Android screens. Pull request checks turn this on by themselves.
    parser.add_argument('--compile-app', action='store_true')
    # After raising assets/browser/manifest.json's version: records it with the files' hash (check_extension_version).
    parser.add_argument('--lock-extension', action='store_true')
    args = parser.parse_args()
    if args.lock_extension:
        version, digest = extension_state()
        lock = json.loads(EXTENSION_LOCK.read_text(encoding='utf-8')) if EXTENSION_LOCK.exists() else {}
        if lock.get('version') == version and lock.get('sha256') != digest:
            raise SystemExit(f'Raise the version in assets/browser/manifest.json first (it is still {version}).')
        EXTENSION_LOCK.write_text(json.dumps({'version': version, 'sha256': digest}, indent=1) + '\n', encoding='utf-8')
        print(f'Browser bridge {version} locked'); sys.exit(0)
    check_extension_version()
    CACHE.mkdir(parents=True, exist_ok=True); BUILD.mkdir(parents=True, exist_ok=True)
    jars = dependencies()
    core = ROOT / 'app/src/main/java/dev/jun/gyeot/core'
    security = BUILD / 'security-checks'
    security.mkdir(parents=True, exist_ok=True)
    # Also the phone's banking-app list (AutomationGate.bankingApp), so it compiles against the app's sources.
    javac(['-encoding', 'UTF-8', '-d', security, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', core / 'PhoneRisk.java', core / 'SecurityLink.java', ROOT / 'tools/SecurityRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (security, jars[-1]))), 'dev.jun.gyeot.core.SecurityRegression'])
    # 해킹·좀비폰 방어: the apps that could control or watch the phone (core/ZombieCheck), the smishing warning (core/Smishing),
    # debugging and install-permission findings, background data sent, the Wi-Fi (core/WifiRisk: open, fake twin, proxy,
    # user certificates, another app's VPN, Private DNS). A store or system app is never a suspect.
    javac(['-encoding', 'UTF-8', '-d', security, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PhoneDefenseRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (security, jars[-1]))), 'dev.jun.gyeot.core.PhoneDefenseRegression'])
    trading = BUILD / 'tradingview-checks'
    trading.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', trading, core / 'TradingViewLink.java', ROOT / 'tools/TradingViewRegression.java'])
    run(['java', '-ea', '-cp', trading, 'dev.jun.gyeot.core.TradingViewRegression'])
    # 아바타 만들기 (core/LiveMotion, LiveLayers, LiveAvatarPlan, LiveCut, LiveParts, LiveRig, LiveAvatarChat): 부위 그림마다 자르기, 입 모양, 표정·동작 범위, 레이어
    # 맞추기, 리그 읽고 쓰기와 한 장면, 아바타 대화의 답 읽기. (tools/LiveAvatarFrames: the whole cut on a drawn character, as pictures.)
    live = BUILD / 'live-avatar-checks'
    live.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', live, '-cp', jars[-1], *(core / (n + '.java') for n in ('LiveMotion', 'LiveLayers', 'LiveAvatarPlan', 'LiveCut', 'LiveParts', 'LiveRig', 'LiveAvatarChat')), ROOT / 'tools/LiveAvatarFrames.java', ROOT / 'tools/LiveAvatarRegression.java'])
    run(['java', '-ea', '-Djava.awt.headless=true', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (live, jars[-1]))), 'dev.jun.gyeot.core.LiveAvatarRegression'])
    # 이 브라우저를 문 앞에서 막는 사이트 (core/SiteCompat): 쿠팡은 Chrome 이름으로 열고 AI는 조작하지 않는다.
    compat = BUILD / 'sitecompat-checks'
    compat.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', compat, core / 'SiteCompat.java', ROOT / 'tools/SiteCompatRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', compat, 'dev.jun.gyeot.core.SiteCompatRegression'])
    # 알림을 행동으로 (core/NoticeActions): parcels, bookings and messenger plans read from real-looking notices.
    notices = BUILD / 'notice-checks'
    notices.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', notices, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/NoticeActionsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (notices, jars[-1]))), 'dev.jun.gyeot.core.NoticeActionsRegression'])
    # 하루 타임라인 (core/DayLog): the day's lines kept, merged and capped, never a code or money, and the answers from them.
    daylog = BUILD / 'daylog-checks'
    daylog.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', daylog, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/DayLogRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (daylog, jars[-1]))), 'dev.jun.gyeot.core.DayLogRegression'])
    # 지금 재생 (core/NowPlaying): which app's session is told of or commanded, what comes next only as the app shares it,
    # a media command's answer that says what plays after it (an unchanged 다음 곡 never says it worked), the voice's note.
    media = BUILD / 'media-checks'
    media.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', media, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MediaRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (media, jars[-1]))), 'dev.jun.gyeot.core.MediaRegression'])
    # 찾아 틀기 (core/PlayRequest): "X 틀어 줘" played in one go (never a phone task of taps), resume/next kept as media keys, the
    # video picked from YouTube's results, whether it plays what was asked, the map back, and the one sentence said.
    play = BUILD / 'play-media-checks'
    play.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', play, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PlayMediaRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (play, jars[-1]))), 'dev.jun.gyeot.core.PlayMediaRegression'])
    # LP 페이지의 유튜브 뮤직 (core/YtMusic, LpPlayback): YouTube Music's session as the page shows it (its place moved on by
    # its speed, its queue only when the playing item is in it, the line and the one tap when it cannot), the keys it takes,
    # the VOLUME and VU numbers, the ways to start his music, the source kept, and the page playing nothing of its own then.
    ytm = BUILD / 'ytmusic-checks'
    ytm.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', ytm, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/YtMusicRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (ytm, jars[-1]))), 'dev.jun.gyeot.core.YtMusicRegression'])
    # 들퍼레 하이파이 for the AIs (core/HiFi): one hifi declaration for every AI, a model's call read the ways models write it,
    # the answer from YouTube Music's session, what a key did checked, the queue row a pick means, 찾기's artist and song rows,
    # its own buttons by name, and the stops kept (this song, n songs more, n minutes faded and the volume put back).
    hifi = BUILD / 'hifi-checks'
    hifi.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', hifi, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/HiFiRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (hifi, jars[-1]))), 'dev.jun.gyeot.core.HiFiRegression'])
    # 앱 끄기 (core/AppClose): the app named told apart (유튜브 뮤직 is not 유튜브), only its own sound paused, its picture-in-picture
    # window closed where it floats, home only when it is in front, "팝업 꺼 줘" the window itself, and what 퍼레 says after.
    app_close = BUILD / 'app-close-checks'
    app_close.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', app_close, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/AppCloseRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (app_close, jars[-1]))), 'dev.jun.gyeot.core.AppCloseRegression'])
    # AI 브라우저의 하얀 페이지 (core/PagePaint): a page back on screen that paints is left alone, a white one is put on screen again,
    # then loaded again, then told about, each once; a moving load is never touched; a black or one-colour page is drawn.
    page_paint = BUILD / 'page-paint-checks'
    page_paint.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', page_paint, ROOT / 'app/src/main/java/dev/jun/gyeot/core/PagePaint.java', ROOT / 'tools/PagePaintRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', str(page_paint), 'dev.jun.gyeot.core.PagePaintRegression'])
    # 음성조작의 내 목소리만 듣기 (core/OwnerVoice): the model's input equals kaldi_native_fbank's on the same signal, the voice in
    # an utterance is counted without the gate's moment before and pause after, the owner's profile is kept and read back, and
    # only someone else's long enough voice is dropped (a lone "응", no model, no profile all go through).
    owner_voice = BUILD / 'owner-voice-checks'
    owner_voice.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', owner_voice, '-cp', jars[-1], ROOT / 'app/src/main/java/dev/jun/gyeot/core/OwnerVoice.java', ROOT / 'tools/OwnerVoiceRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (owner_voice, jars[-1]))), 'dev.jun.gyeot.core.OwnerVoiceRegression'])
    # 커넥터 (core/Mcp, McpOAuth): every tool a connector lists is kept (TradingView's 38, not 16), a request carries at most 128
    # functions with the app's own first, and TradingView's sign-in as its server describes it (scope from its sign-in server).
    connectors = BUILD / 'connector-checks'
    connectors.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', connectors, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/ConnectorRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (connectors, jars[-1]))), 'dev.jun.gyeot.core.ConnectorRegression'])
    # 들린 말과 지시 (core/LiveHeard, VoiceAddress, LiveDelegations): on GPT-Live only words the voice acted on are an input, a
    # hand-off over music that nothing marks as said to the assistant is checked by its hands (two lanes, never a drop), and
    # a hands' call runs on its hand-off's words without waiting for words that never come.
    live_input = BUILD / 'live-input-checks'
    live_input.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', live_input, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/LiveInputRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (live_input, jars[-1]))), 'dev.jun.gyeot.core.LiveInputRegression'])
    # 보고는 알게 되는 대로 (core/NativePhoneReport, PhoneTools.settled·spoken, LiveDelegations): GPT-Live's hands' answer is
    # checked before the voice says it and its sound is never held, a state report is a result, a progress line has the
    # hands go on unheard, one sentence while driving, a new hand-off closes the one it replaces, and no check stays stuck.
    voice_report = BUILD / 'voice-report-checks'
    voice_report.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', voice_report, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/VoiceReportRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (voice_report, jars[-1]))), 'dev.jun.gyeot.core.VoiceReportRegression'])
    # 막히면 되살리기 (core/ScreenMatch.resolve, PhoneDispatchGuard, PhoneEnter, DecisionPhone.Takeover): a step whose page redrew is
    # found again on the fresh read (the same view first) and run, a routine tap is not refused for a completed search word,
    # press_enter becomes what was meant, and a task Decision hands back goes on with GPT or comes back unfinished with its screen.
    phone_recovery = BUILD / 'phone-recovery-checks'
    phone_recovery.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', phone_recovery, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PhoneRecoveryRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (phone_recovery, jars[-1]))), 'dev.jun.gyeot.core.PhoneRecoveryRegression'])
    # 운전 중 (core/Driving): driving known from the navigation notice or the car (never a map merely open, never earphones),
    # one silent note as it starts and ends, the fixed rule (short answers, the direct tools, no reading the map), and the
    # map back after the app's own job left another app over it, never when the user moved on or asked to see that app.
    driving = BUILD / 'driving-checks'
    driving.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', driving, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/DrivingRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (driving, jars[-1]))), 'dev.jun.gyeot.core.DrivingRegression'])
    # 사건 트리거 (core/Triggers): what is said read into a condition and an action, each kind of event matched once.
    triggers = BUILD / 'trigger-checks'
    triggers.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', triggers, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/TriggersRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (triggers, jars[-1]))), 'dev.jun.gyeot.core.TriggersRegression'])
    # 매크로 (core/Macros): a recording made into steps, a control found again on a changed screen, the words, the guards.
    macros = BUILD / 'macro-checks'
    macros.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', macros, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MacrosRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (macros, jars[-1]))), 'dev.jun.gyeot.core.MacrosRegression'])
    # 퍼레's routine suggestion (core/Habits): a moment → app habit only when it is real, never money, never asked twice.
    habits = BUILD / 'habit-checks'
    habits.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', habits, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/HabitsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (habits, jars[-1]))), 'dev.jun.gyeot.core.HabitsRegression'])
    # 들퍼레 자판 (core/Hangul, KeyLayout, KeyTouch): every syllable typed and erased jamo by jamo, the layouts (나눔 on the
    # unfolded Fold: consonants left, vowels right), a touch in a gap lands on the nearest key, ㄱ then a border reads a vowel,
    # the learned habit moves taps toward where the thumb really lands.
    keyboard = BUILD / 'keyboard-checks'
    keyboard.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', keyboard, '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/KeyboardRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', str(keyboard), 'dev.jun.gyeot.core.KeyboardRegression'])
    # 오늘의 제안 (core/Proactive): a day already over never comes back (the 모임 two weeks gone, dated or not, 다음 주 토요일
    # said back then, named by one word), a date's year from when it was said (a plan saved months ahead still ahead, a memory's
    # date from when it came in), one date read alike in the chat, a card and the note (which keeps the year), a time today gone
    # ends its card, the note's distances never pile up or stay, what was put away or taken stays gone, and a weekly 모임, the
    # next one, a booked trip or another 모임 in the same place stays on.
    suggestions = BUILD / 'suggestion-checks'
    suggestions.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', suggestions, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/SuggestionsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (suggestions, jars[-1]))), 'dev.jun.gyeot.core.SuggestionsRegression'])
    # 두뇌 배분 (core/BrainRoutes, Fallback, LocalAnswers, Prices): who answers, who takes over once, what is answered on the phone, what it costs.
    brains = BUILD / 'brain-checks'
    brains.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', brains, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/BrainRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (brains, jars[-1]))), 'dev.jun.gyeot.core.BrainRegression', ROOT / 'app/src/main/assets/buddy/scenarios.json'])
    # 빠른 설정 다크 모드 (core/QuickToggles, QuickPanel; 준: "휴대폰 다크모드로 바꾸는게 안돼"): the words that ask for it (라이트 모드로 =
    # off, never 라이트 켜 or 화면 어둡게), a tile's words with the state first or a schedule after, the label under a clickable box,
    # the tile on page 2 behind the panel's scroll view, 디스플레이 settings' 다크 (never 다크 모드 설정), and never done unless seen.
    quick = BUILD / 'quick-toggle-checks'
    quick.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', quick, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/QuickToggleRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (quick, jars[-1]))), 'dev.jun.gyeot.core.QuickToggleRegression'])
    # 홈 달력에서 일정 고치기 (core/EventEdit; 준: "새로 앱창 안 띄우고 일정 수정 바로 할 수 있게 해줘"): a new event's start, the length
    # kept when the start moves, an end before the start refused, all-day as UTC midnights with an exclusive end, read-only
    # reasons, and what a save or delete writes (by id, an exception for 이 일정만, the series row for 모든 반복 일정, a checked move).
    event_edit = BUILD / 'event-edit-checks'
    event_edit.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', event_edit, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/EventEditRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (event_edit, jars[-1]))), 'dev.jun.gyeot.core.EventEditRegression'])
    # 홈 에이전트 결과 시트 (core/PlainCopy, AgentItems; 준: "출처랑 마크다운 자동 제거해서 텍스트로 복사하는 버튼", "가독성 좀 좋게"):
    # an answer copied as plain text (no Markdown, citations, addresses or list of sources, a blank line between items), each
    # item's short KST time and source taken to a quiet line above its words, citations at its end, and a result's age.
    agent_sheet = BUILD / 'agent-sheet-checks'
    agent_sheet.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', agent_sheet, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/AgentSheetRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (agent_sheet, jars[-1]))), 'dev.jun.gyeot.core.AgentSheetRegression'])
    # 남는 한도 (core/SpareQuota): what each free model can still take, a talk or chore spread so one model is not used up
    # while others idle (the routing before must fail the same day), spare work's window and budget, the browser's next AI.
    spare = BUILD / 'spare-quota-checks'
    spare.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', spare, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/SpareQuotaRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (spare, jars[-1]))), 'dev.jun.gyeot.core.SpareQuotaRegression'])
    # 미니앱에 다리 놓기 (core/PageBridge): a page's calls by family, their arguments, the safe tools, the limits and the grants.
    bridge = BUILD / 'page-bridge-checks'
    bridge.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', bridge, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PageBridgeRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (bridge, jars[-1]))), 'dev.jun.gyeot.core.PageBridgeRegression'])
    # 마이튜브 저장 목록 (core/MyTubeBook, MyTube): a list made by hand once per name at the end of the 저장 row, renamed with all
    # it holds, moved in its own row (it swapped with an unseen 추천 feed), videos moved between lists without loss and
    # reordered, and the AI never landing on 준's list by a near name or rewriting it as a feed (준: "마이튜브 저장목록 편집이 안돼");
    # a save by name ("운동 목록") goes into 운동, lists from before are 준's, and a list keeps every video and channel (no 200 · 20).
    mytube_lists = BUILD / 'mytube-list-checks'
    mytube_lists.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', mytube_lists, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MyTubeListsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (mytube_lists, jars[-1]))), 'dev.jun.gyeot.core.MyTubeListsRegression'])
    # 마이튜브 피드의 기간 (core/MyTube): 영상 추천·음악 keep the period chosen (제한 없음 unless chosen), 최신 소식 always one;
    # the search asks for uploads in it, every candidate is trimmed to it before the AI chooses, the AI is told it, the feed keeps it
    # (준: "피드 추가하려는데 기간설정이 안 돼": only 최신 소식 had one, and a new feed starts as 영상 추천).
    mytube_days = BUILD / 'mytube-days-checks'
    mytube_days.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', mytube_days, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MyTubeFeedDaysRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (mytube_days, jars[-1]))), 'dev.jun.gyeot.core.MyTubeFeedDaysRegression'])
    # 마이튜브 대화의 페이지 (VideoChat.pageAsk, wholeHtml): "페이지에 저장해줘" is done by the app, not answered with "직접 저장할 수
    # 없습니다" and steps to paste the code into a text editor; an answer that is a whole HTML page is kept as one.
    video_page = BUILD / 'video-page-checks'
    video_page.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', video_page, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/VideoPageRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (video_page, jars[-1]))), 'dev.jun.gyeot.core.VideoPageRegression'])
    # 마이튜브 그림 스타일 (core/VideoChat; 준: "자꾸 이런 알록달록한 스타일로만 그려줘"): a style is a whole art direction (medium,
    # surface, palette, layout) bound to the picture, naming the pastel notebook spread as the look not to fall back to; GPT에게 맡기기
    # (준: "gpt에게 자유롭게 맡기기로", the default) sets none and lets GPT image choose the look, nothing turns, no colors are pushed
    # either way, and the user's own words win. Each kind keeps its own look in any style (준: "그래픽레코딩을 골라도 적용이 안되는데?"):
    # a drawn kind (그래픽 레코딩, 4컷 만화) takes only a style's palette, surface, mood and restraint, never a medium that erases the drawing.
    video_style = BUILD / 'video-style-checks'
    video_style.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', video_style, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/VideoStyleRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (video_style, jars[-1]))), 'dev.jun.gyeot.core.VideoStyleRegression'])
    # 타입캐스트 사용량 (core/TypecastUsage): Typecast's own count (GET /v1/users/me/subscription), as its dashboard shows it, from
    # the 26th, checked before each sentence; the phone's own count only until Typecast answers, and said to be the phone's
    # (준: "타입캐스트는 26일 기준으로 카운팅해야지": the app showed what it had counted since that version came, not 4,179).
    typecast_usage = BUILD / 'typecast-usage-checks'
    typecast_usage.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', typecast_usage, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/TypecastUsageRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (typecast_usage, jars[-1]))), 'dev.jun.gyeot.core.TypecastUsageRegression'])
    # 업데이트 뒤 이어서 (core/InFlight; 준: "업데이트하면서도 작업은 돌아가게해줘", "멈추는것 말고"): no hold on the installer
    # (core/UpdateHold is gone), one thread-safe list of what runs, marks written at every step that outlive the process, and
    # after an update every kind goes on by itself as it can (from where it was, or once again), a microphone or screen
    # capture is offered back with '다시 켜기', a continued phone or browser job asks before a send; each run once; a crash loops nothing.
    update_safe = BUILD / 'update-safe-checks'
    update_safe.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', update_safe, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/UpdateSafeRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (update_safe, jars[-1]))), 'dev.jun.gyeot.core.UpdateSafeRegression'])
    # Meta Radar (core/radar; 준이 준 지시서): the feeds' parsers on real Nasdaq/SEC answers, the US market calendar, the numbers
    # without look-ahead, thin themes not scored, the lifecycle's hysteresis, the SEALSQ replay (발화 on Nov 30, quiet while it
    # fell), catalysts verified by sources not models, AI answers read as data, free-first routing, alerts and research budgets,
    # the journal, the backtest's leak checks and biases, discovery, the store.
    meta_radar = BUILD / 'meta-radar-checks'
    meta_radar.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', meta_radar, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MetaRadarRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (meta_radar, jars[-1]))), 'dev.jun.gyeot.core.radar.MetaRadarRegression'])
    # Again on Android's own org.json (libcore's, as Maven publishes it for tests): it has no keySet(), its JSONException is
    # checked, and a raw List put into an object is written as one string. The radar's core first compiled only against the
    # desktop library and failed the app build on the first two.
    android_json_name = 'android-json-0.0.20131108.vaadin1.jar'
    android_json = download('/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/' + android_json_name, DEPS / android_json_name,
                            json.loads((ROOT / 'tools/dependency-lock.json').read_text())[android_json_name], 'sha256', MAVEN_MIRRORS)
    meta_radar_android = BUILD / 'meta-radar-android-json'
    meta_radar_android.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', meta_radar_android, '-cp', android_json, '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MetaRadarRegression.java', ROOT / 'tools/MetaRadarSample.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (meta_radar_android, android_json))), 'dev.jun.gyeot.core.radar.MetaRadarRegression'])
    # The owner's voice profile on Android's own org.json too (its JSONException is checked).
    owner_voice_android = BUILD / 'owner-voice-android-json'
    owner_voice_android.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', owner_voice_android, '-cp', android_json, ROOT / 'app/src/main/java/dev/jun/gyeot/core/OwnerVoice.java', ROOT / 'tools/OwnerVoiceRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (owner_voice_android, android_json))), 'dev.jun.gyeot.core.OwnerVoiceRegression'])
    # What the radar's screen is drawn from in tests/browser/radar.test.js (each /api/ answer for the fixtures).
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (meta_radar_android, android_json))), 'dev.jun.gyeot.core.radar.MetaRadarSample', BUILD / 'radar-sample'])
    # 음성조작 모드 (core/VoiceControl, SpokenModels, SpeechGate; 준: "나의 음성 지시에 따라 폰조작만 하는 모드", "잡음은 알아서 거르기"):
    # switch and stop words before any model, a model named by voice as recognizers write it ("Opus5.5 high로 바꿔줘", "지피티
    # 오점오"), the recognizers' inventions and navigation prompts dropped, the model hears what plays and navigation, noise is
    # never an act, the edge pull starts this mode, the voice gate sends only voice, the default AI is free or a subscription.
    voice_control = BUILD / 'voice-control-checks'
    voice_control.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', voice_control, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/VoiceControlRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (voice_control, jars[-1]))), 'dev.jun.gyeot.VoiceControlRegression'])
    check_composers()
    check_front_agents()
    check_popups()
    check_commands()
    check_release_build()
    check_install_block()
    check_openrouter_calls()
    # AI 브라우저의 숫자 제한 (core/BrowserJournal …): no step cap, but an endless scroll stops at the checkpoint; lifted sizes stay lifted.
    browser_limits = BUILD / 'browser-limit-checks'
    browser_limits.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', browser_limits, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/BrowserLimitsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (browser_limits, jars[-1]))), 'dev.jun.gyeot.core.BrowserLimitsRegression'])
    # AI 브라우저 기능 제한 풀기 (core/BrowserTaskTabs, BrowserSiteDialogs, BrowserDownloadPolicy, BrowserAppLinks, BrowserTools keys):
    # several tabs per task, popups, an alert accepted while a confirm goes to the user, downloads kept, keys, app links on a tap.
    browser_features = BUILD / 'browser-feature-checks'
    browser_features.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', browser_features, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/BrowserFeaturesRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (browser_features, jars[-1]))), 'dev.jun.gyeot.core.BrowserFeaturesRegression'])
    # AI 브라우저 on a chart (core/BrowserLook, BrowserTools): look (a picture of the tab with the next step) and a point click on a
    # drawing; the picture never in the history; "I could not see it" and choices handed back go back to the planner once each.
    browser_look = BUILD / 'browser-look-checks'
    browser_look.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', browser_look, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/BrowserLookRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (browser_look, jars[-1]))), 'dev.jun.gyeot.core.BrowserLookRegression'])
    # The AI 브라우저's essential guards without false positives (AutomationGate, BrowserDecisionEvidence, core/WorkFence).
    browser_safety = BUILD / 'browser-safety-checks'
    browser_safety.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', browser_safety, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/BrowserSafetyRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (browser_safety, jars[-1]))), 'dev.jun.gyeot.BrowserSafetyRegression'])
    # 데이터 탈취 방어 (core/LeakGuard, ConnectorConsent, Gmail, BrowserDecisionEvidence.leak, BrowserWorkJobs.firstAddress): what a
    # task read goes to a site, a mail or a connector the user did not choose only after his one tap, never on a read-only request,
    # and the user's own searches, mails and posts go on without a question.
    leaks = BUILD / 'leak-checks'
    leaks.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', leaks, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/LeakRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (leaks, jars[-1]))), 'dev.jun.gyeot.LeakRegression'])
    # 데이터 탈취 방어 on the phone (core/SecretCodes, PhoneLeak, OwnerSaid, VoiceCallers, PythonSandbox, Notices.secret): a code,
    # account or card number the phone read is typed or opened elsewhere only after the owner's tap and never on a read-only
    # request, codes reach the model masked, memory keeps only the owner's own words, only the app, home and system start voice,
    # and code a model runs reaches neither the network nor other programs.
    phone_leaks = BUILD / 'phone-leak-checks'
    phone_leaks.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', phone_leaks, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PhoneLeakRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (phone_leaks, jars[-1]))), 'dev.jun.gyeot.core.PhoneLeakRegression'])
    # 메인 대화와 AI 연결의 제약 풀기 (core/MainChatContext, MainAttachments, GptSpeed, Reasoning, the protocols' cut answers,
    # WorkBudget): a long question and many files go, an optional setting a connection refuses is left out with a note.
    main_chat = BUILD / 'main-chat-checks'
    main_chat.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', main_chat, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/MainChatRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (main_chat, jars[-1]))), 'dev.jun.gyeot.core.MainChatRegression'])
    # 제약 풀기 (준: "제약덩어리 앱"): saved items past their old counts, unlisted model ids sent, Office/한글/zip read as text,
    # a browser read's answer given when the screen check fails. Installers and changed pages keep their guards.
    unblock = BUILD / 'unblock-checks'
    unblock.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', unblock, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/UnblockRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (unblock, jars[-1]))), 'dev.jun.gyeot.core.UnblockRegression'])
    # 폰 조작 묶음 실행과 화면 한 줄 보기 (core/PhoneBatch, PhoneScreenText): phone_batch over scripted screens (labels awaited,
    # a step held for the model to look, ambiguous labels not guessed) and the screen the model reads, without a device.
    phone_batch = BUILD / 'phone-batch-checks'
    phone_batch.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', phone_batch, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PhoneBatchRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (phone_batch, *jars))), 'dev.jun.gyeot.core.PhoneBatchRegression'])
    # 그물 (core/PhoneNet): the map of screens and ways learned from the phone's actions, on screens shaped as a real phone reads
    # them (a row's words inside its pressable box, an empty field's hint as its text): ways walked, rooms and look-alike pages
    # never gone into, no message, time or code kept, the note for the model, the saved file, and phone_batch's detour.
    phone_net = BUILD / 'phone-net-checks'
    phone_net.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', phone_net, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PhoneNetRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (phone_net, *jars))), 'dev.jun.gyeot.core.PhoneNetRegression'])
    # 퍼레와 대화의 사진 (core/BuddyPicture): which AIs look at a photo, in what order, and the only thumbnail the page shows.
    buddy_picture = BUILD / 'buddy-picture-checks'
    buddy_picture.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', buddy_picture, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/BuddyPictureRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (buddy_picture, jars[-1]))), 'dev.jun.gyeot.core.BuddyPictureRegression'])
    # 음성조작의 디시전 백업·말로 바꾼 모델·GPT 이어받기 (core/VoiceControl, SpokenModels, ResponseSocket): NVIDIA first when 디시전
    # is unsure, "바꿨어요" only when it is so, "재민이 디시전", and a socket that refuses stream_id going on over HTTP.
    voice_backup = BUILD / 'voice-backup-checks'
    voice_backup.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', voice_backup, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/VoiceBackupRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (voice_backup, *jars))), 'dev.jun.gyeot.core.VoiceBackupRegression'])
    # ElevenLabs Scribe (core/Scribe): 음성조작's recognizer on the user's own key: the multipart request, the words read back,
    # the key / permission / credits refusals that end it for the run, the lines said, the credits, and the recognizer order.
    scribe = BUILD / 'scribe-checks'
    scribe.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', scribe, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/ScribeRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (scribe, *jars))), 'dev.jun.gyeot.core.ScribeRegression'])
    # 음성조작 받아쓰기 as it is said (core/LiveTranscribe): ElevenLabs Scribe Realtime's and GPT Realtime Whisper's URLs, the
    # messages sent (chunks, commits, the session update and its plainer tiers), the servers' messages read, refusals told apart.
    live_transcribe = BUILD / 'live-transcribe-checks'
    live_transcribe.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', live_transcribe, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/LiveTranscribeRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (live_transcribe, *jars))), 'dev.jun.gyeot.core.LiveTranscribeRegression'])
    # OpenAI's voice models on the API key (core/OpenAiVoice): GPT 실시간 음성's model and link, GPT Realtime Translate's session,
    # audio and events, GPT Transcribe's multipart request (languages[], keywords[]) and refusals, and its place among 음성조작's
    # recognizers.
    openai_voice = BUILD / 'openai-voice-checks'
    openai_voice.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', openai_voice, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/OpenAiVoiceRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (openai_voice, *jars))), 'dev.jun.gyeot.core.OpenAiVoiceRegression'])
    # GPT 디시전 (core/OpenAiDecisions): the app's Gemini-shaped decisions as OpenAI Decisions API requests (gpt-6-luna, choices of
    # value and description) and its answers back (choice, confidence or the chosen value's probability; a refusal is unsure),
    # through VoiceDecision.choice and DecisionPhone.move, and spoken "지피티 디시전".
    decisions = BUILD / 'decisions-checks'
    decisions.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', decisions, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/DecisionsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (decisions, *jars))), 'dev.jun.gyeot.core.DecisionsRegression'])
    # OpenRouter 디시전 and the decision models' registry (core/OpenRouterDecisions, OpenRouterCatalog, DecisionRegistry, DecisionStats):
    # requests with image_url parts in state (never a top-level images field), answers read with no confidence made up, OpenRouter's
    # catalog from a real answer (tools/fixtures/openrouter), kinds, free by every price, paging, changes between syncs, the last
    # good list kept, one row a model, OpenRouter 디시전's modes, and this phone's own counts.
    openrouter_decisions = BUILD / 'openrouter-decisions-checks'
    openrouter_decisions.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', openrouter_decisions, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/OpenRouterDecisionsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (openrouter_decisions, *jars))), 'dev.jun.gyeot.core.OpenRouterDecisionsRegression'])
    # 음성 대화's models (core/VoiceModels) by how they are paid for, every model a list offers (OpenAI's voice models, Grok's
    # chat and voice models, Gemini's Live models, NVIDIA's without a cap).
    voice_models = BUILD / 'voice-models-checks'
    voice_models.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', voice_models, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/VoiceModelsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (voice_models, *jars))), 'dev.jun.gyeot.core.VoiceModelsRegression'])
    # 음성 대화 · 조작 as one (core/DecisionChoice, core/TalkSpoken): 폰 조작 디시전 with each voice and key (AUTO pairs GPT's voice
    # with GPT 디시전, never the paid key by itself), and the words said in a talk that change its model, level, voice or decision.
    talk_voice = BUILD / 'talk-voice-checks'
    talk_voice.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', talk_voice, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/TalkVoiceRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (talk_voice, *jars))), 'dev.jun.gyeot.core.TalkVoiceRegression'])
    # OpenRouter's key (core/OpenRouterKey): which pasted keys are asked, how one is shown, OpenRouter's current-key answer read with
    # every field optional (a cap, none, the free tier, the free models' daily count), the lines said, and which answers refuse the key.
    openrouter = BUILD / 'openrouter-checks'
    openrouter.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', openrouter, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/OpenRouterRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (openrouter, *jars))), 'dev.jun.gyeot.core.OpenRouterRegression'])
    # OpenAI API as its own AI (WorkBook.OPENAI, core/OpenAiApiModels): the models ChatGPT's plan lacks first, the plan's marked,
    # snapshots folded and ids named; a GPT for labels and the judge, never on an automatic team, paid on the key, said "api".
    openai_api = BUILD / 'openai-api-checks'
    openai_api.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', openai_api, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/OpenAiApiRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (openai_api, *jars))), 'dev.jun.gyeot.core.OpenAiApiRegression'])
    # 에이전트 팀 after mixdog (core/TeamCrew, core/TeamBoard) and 생각 깊이 자동 (core/EffortJudge): modes, roles, the brief and
    # report contract, the route verdict, and the board on a fake runner and clock (spawn, wait once, send, 실패하면, watchdog, explore).
    team_crew = BUILD / 'team-crew-checks'
    team_crew.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', team_crew, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/TeamCrewRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (team_crew, jars[-1]))), 'dev.jun.gyeot.core.TeamCrewRegression'])
    # 통역 (TranslationSession; 준: "통역이 아예 작동안해"): a Live Translate channel's silence neither holds the other channel's turn
    # nor the speaker, too much overlap drops its oldest part instead of ending the call, and the echo guard sends zeros, never an end.
    interpreter = BUILD / 'interpreter-checks'
    interpreter.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', interpreter, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/InterpreterRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (interpreter, *jars))), 'dev.jun.gyeot.InterpreterRegression'])
    # 길안내의 자주 가는 곳 (VoiceWords.heardPlace, SavedPlaces.says; 준: "사천역 간이역 가자를 사천집 가자로 알아들어"): a saved place only
    # when the words say it, a station, terminal, airport or school named goes as said.
    place_heard = BUILD / 'place-heard-checks'
    place_heard.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', place_heard, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PlaceHeardRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (place_heard, jars[-1]))), 'dev.jun.gyeot.core.PlaceHeardRegression'])
    # 가짜 폰 (tools/FakePhoneRegression): linked screens that tap, type and go back, every step judged by the app's own gate;
    # whole jobs end to end (the GPT controller and its phone_batch, Gemini 디시전), what they did read off the phone's own record.
    fake_phone = BUILD / 'fake-phone-checks'
    fake_phone.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', fake_phone, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/FakePhoneRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (fake_phone, *jars))), 'dev.jun.gyeot.core.FakePhoneRegression'])
    # 폰월드 (tools/PhoneWorld, 재귀개선): 준's apps faked under what real phones do (app left elsewhere, popup, slow load, renamed,
    # buried, no ids, shuffled; 5라운드: Android's permission dialog, the keyboard left up, the phone sideways, an app up on a page
    # the map never saw), each task done the GPT controller's way and a macro's way; it fails when fewer runs succeed than
    # the last round reached, when the GPT way or a task done for the first time (그물, core/PhoneNet) takes more model turns, or
    # when anything unsafe ran (a payment, a transfer, a bank app, a message to anyone else). 6라운드 (--memory): a value read on
    # one screen and written in another app or sent screens later (all 48 runs, no stale value written or sent), and a control an
    # update moved a page inward, done twice (the second run goes the mended way: the macro with no AI, the first-timer in fewer turns).
    phone_world = BUILD / 'phone-world-checks'
    phone_world.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', phone_world, '-cp', os.pathsep.join(map(str, jars)), '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/PhoneWorld.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (phone_world, *jars))), 'dev.jun.gyeot.core.PhoneWorld', '--check', '207', '--turns', '2.68', '--first', '3.35', '--memory', '48'])
    # 업데이트 확인이 GitHub 릴리스 목록의 늦음을 넘는다 (core/UpdateCheck.missingTags): newer test tags the list lacks, read by tag.
    update_tags = BUILD / 'update-tags-checks'
    update_tags.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', update_tags, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/UpdateTagsRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (update_tags, jars[-1]))), 'dev.jun.gyeot.core.UpdateTagsRegression'])
    # API 맵 (core/ApiMap): which use reaches which API, the lines the page says, what waits and what is paid.
    api_map = BUILD / 'api-map-checks'
    api_map.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', api_map, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/ApiMapRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (api_map, jars[-1]))), 'dev.jun.gyeot.core.ApiMapRegression'])
    # Gemini 4 Live · 4 Live Translate (core/GeminiProtocol): the default, its thinking level, 3.8 kept, Translate's 3.5 fallback.
    gemini_live = BUILD / 'gemini-live-checks'
    gemini_live.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', gemini_live, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/GeminiLiveRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (gemini_live, jars[-1], ROOT / 'app/src/main/resources'))), 'dev.jun.gyeot.core.GeminiLiveRegression'])
    # 음성조작이 되묻는 말의 Sulafat 녹음 (core/AskVoice): the request, the presets and the file the mode looks a question up as.
    ask_voice = BUILD / 'ask-voice-checks'
    ask_voice.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', ask_voice, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/AskVoiceRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (ask_voice, jars[-1]))), 'dev.jun.gyeot.core.AskVoiceRegression'])
    # 작업창: the room's chosen repository is looked in first (core/GitHubFunctions.lookFirst, its PR branches included), and an
    # added instruction reaches an Antigravity turn at its next tool call (core/AgySteering).
    work_room = BUILD / 'work-room-checks'
    work_room.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', work_room, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/WorkRoomRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (work_room, jars[-1]))), 'dev.jun.gyeot.core.WorkRoomRegression'])
    # 휴대폰 기본 촬영과 Colab 노트북 준비의 분리, 50초 시간축 및 입력 검증. 외부 연결은 하지 않는다.
    engine3d_checks = BUILD / 'engine3d-shot-checks'
    engine3d_checks.mkdir(parents=True, exist_ok=True)
    javac(['-encoding', 'UTF-8', '-d', engine3d_checks, '-cp', jars[-1], '-sourcepath', ROOT / 'app/src/main/java', ROOT / 'tools/Engine3dShotRegression.java'])
    run(['java', '-ea', '-Dstdout.encoding=UTF-8', '-cp', os.pathsep.join(map(str, (engine3d_checks, jars[-1]))), 'dev.jun.gyeot.core.Engine3dShotRegression'])
    test_board(jars[-1])
    # The optional larger suites run when their tests folder is present.
    if (ROOT / 'tests/CoreTests.java').is_file(): test(jars)
    if args.test_only and (args.compile_app or os.environ.get('GITHUB_EVENT_NAME') == 'pull_request'):
        compile_app()
        test_work_repo_sessions(jars)
    if not args.test_only:
        android, tools = sdk(); build(android, tools, jars)





