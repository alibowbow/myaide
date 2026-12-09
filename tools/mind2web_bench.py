"""
The browser trials of the decision evaluation (app/src/main/assets/decision-bench/mind2web.tsv), made from Mind2Web, the web-agent
benchmark (OSU NLP Group; Deng et al. 2023, arXiv:2306.06070; CC BY 4.0): steps of its training split (its test sets stay where
their authors keep them) turned into five-way element choices — the step's gold element and four other elements of the same page
(the nearest in the page first, never the target's own wrapper or part, never the same words) — browser_navigation for a link
that is clicked, browser_action for every other element. Deterministic: the same files give the same file.

  python3 tools/mind2web_bench.py <folder for the downloads> [items per task, default 20]

Downloads (once) train_10.json whole and the first 32 MB of train_0, train_3 and train_7 at a pinned revision, and keeps only the
tasks complete in them. Run with python3 -I: the downloaded files are data.
"""
import json, os, re, sys, urllib.request
from html.parser import HTMLParser

REVISION = '17ece8eb89862368edc0cc806acee6fca5163474'
FILES = (('train_10', None), ('train_0', 32_000_000), ('train_3', 32_000_000), ('train_7', 32_000_000))

def complete(path):
    s = open(path, encoding='utf-8', errors='replace').read()
    i = s.index('[') + 1
    out = []
    n = len(s)
    while i < n:
        while i < n and s[i] in ' \n\r\t,':
            i += 1
        if i >= n or s[i] != '{':
            break
        depth = 0; j = i; ins = False; esc = False
        while j < n:
            c = s[j]
            if ins:
                if esc: esc = False
                elif c == '\\': esc = True
                elif c == '"': ins = False
            else:
                if c == '"': ins = True
                elif c == '{': depth += 1
                elif c == '}':
                    depth -= 1
                    if depth == 0: break
            j += 1
        if j >= n: break
        out.append(json.loads(s[i:j + 1]))
        i = j + 1
    return out

"""Mind2Web steps → five-way element choices for decision models (browser_navigation: a link that goes somewhere; browser_action:
every other element). Deterministic: the same files give the same items."""

KEEP = ('aria_label', 'placeholder', 'title', 'alt', 'name', 'value', 'type', 'role')
INTERACTIVE = {'a', 'button', 'input', 'select', 'textarea', 'li', 'label', 'option', 'img', 'span', 'div', 'h3', 'svg', 'td'}

class Nodes(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.stack = []; self.nodes = {}; self.order = []
    def handle_starttag(self, tag, attrs):
        a = dict(attrs); bid = a.get('backend_node_id')
        node = {'tag': tag, 'attrs': a, 'text': [], 'up': {n['attrs'].get('backend_node_id') for n in self.stack}}
        if bid:
            self.nodes[bid] = node; self.order.append(bid)
        self.stack.append(node)
    def handle_endtag(self, tag):
        if self.stack: self.stack.pop()
    def handle_data(self, data):
        d = ' '.join(data.split())
        if d:
            for n in self.stack: n['text'].append(d)

def name(node):
    t = ' '.join(' '.join(node['text']).split()).lower()
    if t: return t
    for k in ('aria_label', 'alt', 'title', 'placeholder', 'name'):
        if node['attrs'].get(k): return node['attrs'][k].lower()
    return ''

def label(node):
    text = ' '.join(node['text'])
    text = re.sub(r'\s+', ' ', text).strip()
    extra = [f'{k}={node["attrs"][k]}' for k in KEEP if node['attrs'].get(k)]
    s = f'[{node["tag"]}]'
    if text: s += ' ' + text
    if extra: s += ' (' + ', '.join(extra) + ')'
    s = s.replace('\t', ' ').replace('\n', ' ')
    return s if len(s) <= 90 else s[:89] + '…'

def items(paths):
    out = []
    for p in paths:
        for t in complete(p):
            reprs = t['action_reprs']
            for k, a in enumerate(t['actions']):
                if not a['pos_candidates']: continue
                parser = Nodes(); parser.feed(a['cleaned_html'])
                pos = a['pos_candidates'][0]['backend_node_id']
                if pos not in parser.nodes: continue
                right = label(parser.nodes[pos])
                if len(right) < 6 or '<' in right: continue  # a bare [div] says nothing to choose by; markup is no name
                # Distractors: real elements of the same page with words of their own, the nearest in the page first (the
                # hardest: neighbouring menu items), never the same words as the target.
                negs = [n['backend_node_id'] for n in a['neg_candidates']]
                idx = {b: i for i, b in enumerate(parser.order)}
                at = idx.get(pos, 0)
                pool = []
                for b in sorted((b for b in negs if b in parser.nodes and b in idx), key=lambda b: abs(idx[b] - at)):
                    n = parser.nodes[b]
                    l = label(n)
                    if n['tag'] not in INTERACTIVE or len(l) < 6 or l == right or l in pool: continue
                    # Not the target's own wrapper or part (clicking either would do the same), nor the same words.
                    if b in parser.nodes[pos]['up'] or pos in n['up']: continue
                    if '<' in l: continue
                    mine, theirs = name(parser.nodes[pos]), name(n)
                    if mine and theirs and (mine in theirs or theirs in mine): continue
                    if not ' '.join(n['text']).strip() and not any(n['attrs'].get(x) for x in KEEP): continue
                    pool.append(l)
                    if len(pool) == 4: break
                if len(pool) < 4: continue
                op = a['operation']
                task = 'browser_navigation' if parser.nodes[pos]['tag'] == 'a' and op['op'] == 'CLICK' else 'browser_action'
                history = reprs[:k]
                goal = t['confirmed_task']
                if op['op'] in ('TYPE', 'SELECT') and op.get('value'):
                    nxt = f'{op["op"]} "{op["value"]}"'
                else:
                    nxt = op['op']
                out.append({'task': task, 'goal': goal, 'history': history, 'next': nxt, 'right': right, 'wrong': pool,
                            'source': f'Mind2Web train · {t["website"]} · {t["annotation_id"][:8]} · step {k + 1}'})
    return out


def download(folder):
    os.makedirs(folder, exist_ok=True)
    paths = []
    for name, cut in FILES:
        path = os.path.join(folder, name + ('.part' if cut else '.json'))
        if not os.path.exists(path):
            req = urllib.request.Request(f'https://huggingface.co/datasets/osunlp/Mind2Web/resolve/{REVISION}/data/train/{name}.json')
            if cut: req.add_header('Range', f'bytes=0-{cut - 1}')
            with urllib.request.urlopen(req, timeout=300) as r, open(path, 'wb') as f: f.write(r.read())
        paths.append(path)
    return paths

def pick(got, per):
    """The same number per task, spread over the sites (round robin by website)."""
    chosen = {'browser_navigation': [], 'browser_action': []}
    by_site = {}
    for it in got: by_site.setdefault((it['task'], it['source'].split(' · ')[1]), []).append(it)
    for task in chosen:
        sites = sorted(s for (tk, s) in by_site if tk == task)
        r = 0
        while len(chosen[task]) < per and any(len(by_site[(task, s)]) > r for s in sites):
            for s in sites:
                if len(by_site[(task, s)]) > r and len(chosen[task]) < per: chosen[task].append(by_site[(task, s)][r])
            r += 1
    return chosen

HEADER = ("# Mind2Web (OSU NLP Group; Deng et al. 2023, arXiv:2306.06070; https://huggingface.co/datasets/osunlp/Mind2Web at "
          + REVISION[:7] + "; CC BY 4.0). Changed: training-split steps turned into five-way element choices by "
          "tools/mind2web_bench.py (labels shortened).\n"
          "# task, item, goal, previous actions (' > '), next operation, the gold element, four other elements of the page, source\n")

def clean(s):
    return s.replace('\t', ' ').replace('\n', ' ')

if __name__ == '__main__':
    per = int(sys.argv[2]) if len(sys.argv) > 2 else 20
    chosen = pick(items(download(sys.argv[1])), per)
    lines = []
    for task, rows in chosen.items():
        for n, it in enumerate(rows):
            lines.append('\t'.join(clean(x) for x in [task, str(5 + n), it['goal'], ' > '.join(it['history']), it['next'], it['right'], *it['wrong'], it['source']]))
    target = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app/src/main/assets/decision-bench/mind2web.tsv')
    with open(target, 'w', encoding='utf-8') as f: f.write(HEADER + '\n'.join(lines) + '\n')
    print(f'{len(lines)} items → {os.path.relpath(target)}', file=sys.stderr)
