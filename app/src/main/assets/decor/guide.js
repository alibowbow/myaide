"use strict";
/*
  퍼레 공략집 (준: "홈화면 설정에서 퍼레 메뉴에 퍼레의 모든 패턴 소품 의상 등을 정리해줘", "마치공략집같이"): everything 퍼레
  has, by chapter, the way a game's guide lists it: how to touch it, what it wears and holds (each drawn on 퍼레 itself, from
  board.js's own BUDDY, one piece at a time), its toys, its plays, its faces and what it does by itself. The words to ask with
  are the app's own (BuddyBoard: window.GUIDE, the first name of each and the others it knows); a tap on an entry opens its
  card, and "퍼레에게 시키기" asks the home screen's 퍼레 for it (GuideApp.ask: now, or when the home screen is shown again).

  Every piece in WEAR, every toy and every play the app knows is in exactly one section here (tests/browser/guide.test.js),
  and every face in FACES has a name: a new one left out fails the test.
*/
const GUIDE = window.GUIDE || {toys: {}, clothes: {}, plays: {}};
const $g = s => document.querySelector(s);
const escG = s => String(s == null ? "" : s).replace(/[&<>"']/g, c => ({"&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"}[c]));

/* ── what it wears and holds ─────────────────────────────── */
/** The sections of 의상 and 손에 드는 것: every id of board.js WEAR once. verb: how it is asked for. */
const WEAR_PARTS = [
  {chapter: "wear", title: "모자·머리", verb: "써 봐", ids: ["cap", "beanie", "muffs", "xmuffs", "phones", "hood", "straw", "visor", "party", "beret", "bucket", "crown", "tiara", "bow",
    "headband", "bandana", "flower", "flowercrown", "sprout", "leaf", "snowtop", "bunny", "catears", "froghat", "mushroom", "berry", "halo", "horns", "witch", "wizard",
    "chef", "chef2", "grad", "pirate", "pirate2", "viking", "cowboy", "cowboy2", "tophat", "sailor", "detective", "santa", "santa2", "elfhat", "antlers", "treehat", "topstar"]},
  {chapter: "wear", title: "얼굴", verb: "써 봐", ids: ["shades", "roundglasses", "heartglasses", "nerdglasses", "monocle", "goggles", "swimgoggles", "mask", "eyepatch", "mustache", "clownnose"]},
  {chapter: "wear", title: "목", verb: "해 봐", ids: ["scarf", "xscarf", "bowtie", "ribbon", "bell", "bells", "pearls", "medal", "lei", "neckbandana", "whistle", "bib", "wreath"]},
  {chapter: "wear", title: "옷", verb: "입어 봐", ids: ["hoodie", "sweater", "xsweater", "pajamas", "raincoat", "apron", "cape", "blanket", "backpack", "mittens"]},
  {chapter: "wear", title: "통째 옷", note: "입으면 다른 것은 같이 입지 않아요", verb: "입어 봐", ids: ["dino", "shark", "panda", "froghood", "bee", "banana", "astro", "knight", "hero", "snowman", "ginger"]},
  {chapter: "hold", title: "먹을 것", verb: "들어 봐", ids: ["coffee", "tea", "cocoa", "lunch", "riceball", "icecream", "popsicle", "lollipop", "watermelon", "fishbread", "sweetpotato"]},
  {chapter: "hold", title: "꽃·자연", verb: "들어 봐", ids: ["sunflower", "tulip", "dandelion", "snowball"]},
  {chapter: "hold", title: "물건", verb: "들어 봐", ids: ["umbrella", "handfan", "book", "balloon", "teddy", "mic", "wand", "camera", "flag", "magnifier", "map", "flashlight", "lantern",
    "bubblewand", "toothbrush", "gift", "luckybag", "pumpkin"]},
  {chapter: "hold", title: "크리스마스", verb: "들어 봐", ids: ["xgift", "cane", "globe", "stocking"]},
  {chapter: "hold", title: "놀이 도구", note: "놀이를 시키면 저절로 들어요", verb: "들어 봐", ids: ["brush", "palette", "telescope", "ukulele", "racket", "bugnet", "fishingrod", "recorder", "wateringcan"]},
  {chapter: "hold", title: "하늘·뒤", verb: "띄워 봐", ids: ["moon", "rainbow", "storm"]}];
/** When it wears a piece by itself (board.js envOf, the phone's own signs): the line on its card. */
const AUTO = {
  cap: "자는 시간(새벽 0~7시)과 밤", pajamas: "자는 시간과 밤", moon: "새벽 0~6시", teddy: "밤에 안고 있어요",
  santa2: "12월 20일부터, 이브 무렵 밤", elfhat: "12월 20일부터 날마다 돌아가며", antlers: "12월 20일부터 날마다 돌아가며", treehat: "12월 20일부터 날마다 돌아가며", santa: "12월 20일부터 날마다 돌아가며",
  topstar: "12월 어떤 날", xmuffs: "추운 12월", xscarf: "추운 12월", xsweater: "추운 12월", bells: "12월 어떤 날", wreath: "12월 어떤 날",
  xgift: "12월 24~25일", cane: "12월 어떤 날", globe: "12월 어떤 날", stocking: "12월 어떤 날", ginger: "크리스마스 어떤 날 (통째 옷)", snowman: "눈 오는 12월 어떤 날 (통째 옷)",
  phones: "이어폰·헤드폰으로 음악을 들을 때", mic: "음악이 나올 때", horns: "10월 31일", witch: "10월 25~30일", pumpkin: "10월 25일부터",
  crown: "1월 1~3일", luckybag: "1월 1~3일", snowtop: "눈 올 때", snowball: "눈 올 때", beanie: "영하일 때", muffs: "5도 아래로 추울 때", mittens: "영하일 때 (눈 없이)",
  scarf: "5도 아래로 추울 때", sweater: "5도 아래로 추울 때", hoodie: "쌀쌀할 때 (6~13도)", hood: "이슬비 올 때", froghat: "비 올 때, 또는 보통 날 가끔",
  umbrella: "비 올 때 (늘)", raincoat: "비 올 때", storm: "천둥 번개 칠 때 (늘)", straw: "덥고 맑을 때 (28도 넘게)", visor: "맑고 따뜻할 때 (20~27도)",
  shades: "맑은 낮", lei: "한여름 더울 때", icecream: "30도 넘는 낮 (12~17시)", handfan: "더울 때", popsicle: "한여름 더울 때",
  chef: "주말 점심시간", apron: "주말 점심, 주먹밥과", party: "토요일", sprout: "3월", flower: "3~5월 (봄)", flowercrown: "4~5월 주말, 또는 보통 날 가끔", mushroom: "10월 어떤 날, 또는 보통 날 가끔", leaf: "9~11월 (가을)",
  coffee: "아침 7~9시", tea: "추운 아침 7~9시", cocoa: "영하인 아침 7~9시", lunch: "점심 12~13시", riceball: "점심 12~13시 (사흘에 하루)", toothbrush: "밤 10시",
  fishbread: "추운 오후 2~6시", sweetpotato: "추운 오후 2~6시", mask: "방해 금지 모드일 때", goggles: "비행기 모드일 때", clownnose: "4월 1일",
  bib: "충전 중 (밥 먹는 중)", blanket: "절전 모드일 때", bowtie: "중절모·베레모와 함께, 또는 가끔", neckbandana: "두건과 함께", ribbon: "머리 리본과 함께, 또는 가끔", bell: "가끔",
  rainbow: "구름 조금 낀 오후 가끔",
  beret: "보통 날 가끔", bucket: "보통 날 가끔", bow: "보통 날 가끔", bunny: "보통 날 가끔", catears: "보통 날 가끔", tiara: "보통 날 가끔", berry: "보통 날 가끔",
  sailor: "보통 날 가끔", wizard: "보통 날 가끔", detective: "보통 날 가끔", chef2: "보통 날 가끔", pirate2: "보통 날 가끔", cowboy2: "보통 날 가끔",
  dino: "가끔 하루 (통째 옷)", shark: "가끔 하루 (통째 옷)", panda: "가끔 하루 (통째 옷)", froghood: "가끔 하루 (통째 옷)", bee: "가끔 하루 (통째 옷)", banana: "가끔 하루 (통째 옷)",
  astro: "가끔 하루 (통째 옷)", knight: "가끔 하루 (통째 옷)"};
/** The plays a piece comes with (board.js PLAYS' props): "책 읽기 할 때" on its card. */
const PROPS_OF = {reading: ["book", "roundglasses"], magic: ["wand", "tophat"], explorer: ["magnifier", "backpack", "map"], radar: ["magnifier"],
  superhero: ["cape"], champion: ["medal", "crown"], rockstar: ["mic", "shades"], singsong: ["mic"], orchestra: ["wand", "bowtie"],
  bubbles: ["bubblewand"], hula: ["lei", "flower"], swim: ["swimgoggles"], crush: ["heartglasses"], daydream: ["heartglasses"],
  secret: ["mustache"], puzzled: ["nerdglasses"], ninja: ["bandana"], sneakattack: ["bandana"], karate: ["headband"], boxing: ["headband"],
  marathon: ["headband", "whistle"], cheerleader: ["bow"], ballerina: ["tiara"], skygaze: ["camera"], cloudwatch: ["camera"],
  snacktime: ["lollipop"], kite: ["visor"], frisbee: ["cap"], goodbye: ["flag"], confetti: ["party"], sadmovie: ["blanket"],
  coffeebreak: ["coffee"], meditate: ["halo"], yoga: ["headband"], brrr: ["scarf", "mittens"], morningstretch: ["toothbrush"],
  painting: ["brush", "palette", "beret"], stargaze: ["telescope"], ukulele: ["ukulele", "lei"], badminton: ["racket", "visor"], gardening: ["wateringcan", "straw"],
  bugcatch: ["bugnet", "straw"], fishing: ["fishingrod", "bucket"], recorder: ["recorder"], basketball: ["headband"]};
const XMAS = new Set(["xmuffs", "santa", "santa2", "elfhat", "antlers", "treehat", "topstar", "xscarf", "bells", "wreath", "xsweater", "snowman", "ginger", "xgift", "cane", "globe", "stocking"]);

/* ── toys ─────────────────────────────────────────────────── */
/** Every toy the app knows (BuddyBoard.TOYS but 치우기) once: its picture-word, and what it does. */
const TOY_PARTS = [
  {title: "톡 쳐서 노는 것", ids: {
    ball: ["⚽", "톡 치면 튀어 올라요 · 퍼레가 차고 놀아요"], beachball: ["🏐", "크고 통통 튀어요"], balloon: ["🎈", "톡 치면 둥실 · 빨리 두 번 치면 펑!"],
    duck: ["🦆", "톡 치면 삑!"], car: ["🚗", "톡 치면 부릉부릉 달려요"], rocket: ["🚀", "톡 치면 3, 2, 1… 발사!"], drum: ["🥁", "톡 치면 둥!"],
    musicbox: ["🎵", "톡 치면 띠링 띠링 노래해요"], top: ["🌀", "톡 치면 돌다가 쿵 쓰러져요"], robot: ["🤖", "태엽을 감으면 걸어가요"], jackbox: ["🎁", "열면 깜짝! 튀어나와요"]}},
  {title: "퍼레가 같이 노는 것", ids: {
    jegi: ["🪶", "떨어지기 전에 톡 차 올리고 몇 번인지 세요"], shuttle: ["🏸", "셔틀콕을 톡 차 올려요 (배드민턴)"], yut: ["🥢", "던지면 도·개·걸·윷·모, 빽도도 나와요"],
    ddakji: ["🟦", "내리쳐서 넘겨요"], bowling: ["🎳", "핀 여섯 개는 위젯이 없는 넓은 바닥에 서요"], hoop: ["🏀", "골대가 바닥 왼쪽에 서고 퍼레가 걸어가 던져요"],
    dice: ["🎲", "톡 치면 굴러요 · “주사위 던져”라고 하면 말한 눈으로 떨어져요"], cube: ["🧩", "톡 치면 맞춰 봐요"], marbles: ["🔮", "구슬치기"],
    blocks: ["🧱", "블록을 쌓아요"], dominoes: ["🀄", "줄 세워서 차르르 쓰러뜨려요"], xylo: ["🎶", "누른 칸의 소리가 나요"], gacha: ["🎰", "캡슐 뽑기 · 나온 것은 모아 둬요"]}},
  {title: "나와 같이 하는 판", note: "장난감 옆에 작은 판이 열려요 · 한 번에 하나만", ids: {
    bubblewrap: ["🫧", "같이 뽁뽁 터뜨려요"], ttt: ["⭕", "틱택토 · 내가 ✕, 퍼레가 ○로 답해요"], cards: ["🃏", "짝 맞추기 카드"],
    easel: ["🎨", "그림판 · 그린 그림은 이젤에 남고 퍼레가 구경해요"]}},
  {title: "구경하고 키우는 것", ids: {
    butterfly: ["🦋", "나비가 날아다녀요"], meteors: ["☄️", "별똥별이 쏟아져요"], bubbles: ["🫧", "비눗방울이 떠올라요"], fortune: ["🗂️", "종이 동서남북 · 그날의 한마디"],
    tramp: ["🤸", "퍼레 밑에 깔고 방방 튀어요"], pot: ["🪴", "물을 주면 싹이 나고 90분마다 자라 꽃이 펴요"]}},
  {title: "크리스마스", ids: {tree: ["🎄", "트리를 꾸미고 불빛을 구경해요"], sleigh: ["🛷", "썰매를 타요"]}}];

/* ── plays ────────────────────────────────────────────────── */
/** Every play (board.js PLAYS) once, by kind. */
const PLAY_PARTS = [
  {title: "춤·음악", icon: "💃", ids: ["dance", "moonwalk", "robotdance", "hula", "shimmydance", "antennadance", "ballerina", "cheerleader", "rockstar", "singsong", "drummer",
    "orchestra", "drumroll", "musicbox", "xylophone", "ukulele", "recorder", "clapping", "applause"]},
  {title: "운동·몸놀이", icon: "🤸", ids: ["jump", "spin", "cartwheel", "handstand", "tumbling", "rolling", "tornado", "yoga", "exercise", "morningstretch", "pushups", "jacks",
    "skipping", "boxing", "karate", "swim", "marathon", "zigzagrun", "sidestep", "pogostick", "swingarms", "trampoline"]},
  {title: "장난·연기", icon: "🎭", ids: ["magic", "ninja", "sneakattack", "hideseek", "peek", "airplane", "helicopter", "superhero", "juggling", "tinyme", "hover", "quicksand",
    "oops", "bananaslip", "melting", "noodle", "jello", "birdie", "dizzyorbit", "explorer", "radar", "secret", "sneezing", "gum", "balloonpop", "rollover", "whatever"]},
  {title: "마음 표현", icon: "💗", ids: ["laughfit", "chuckles", "tantrum", "crush", "shytime", "sadmovie", "selfhug", "champion", "puzzled", "brrr", "daydream",
    "highfives", "goodbye", "comehere"]},
  {title: "쉬기", icon: "☕", ids: ["nap", "meditate", "reading", "coffeebreak", "snacktime", "cloudwatch", "skygaze", "stargaze", "rockingchair", "clock"]},
  {title: "장난감과 놀기", icon: "🧸", note: "그 장난감을 꺼내서 놀아요", ids: ["kickball", "ball", "rolldice", "dice", "puzzlecube", "spintop", "balloonbat", "balloon", "flutter",
    "butterfly", "bubbles", "meteors", "rubberduck", "toycar", "rocket", "beachball", "marbles", "blocks", "jegichagi", "badminton", "yutnori", "ddakjichigi", "bowling",
    "basketball", "windup", "jackinthebox", "gacha", "dominoes", "bubblepop", "tictactoe", "memorygame", "painting", "fortune", "gardening"]},
  {title: "바깥·계절", icon: "🍂", ids: ["kite", "paperplane", "pinwheel", "frisbee", "yoyo", "swing", "seesawride", "fireflies", "confetti", "snowplay", "leafcatch",
    "bugcatch", "fishing", "decorate", "admire", "sleighride"]}];
/** What a play keeps to (board.js: when it does one by itself). */
const PLAY_NOTE = {stargaze: "혼자 할 때는 밤에만", bugcatch: "혼자 할 때는 낮에, 비 안 올 때만", nap: "졸릴 때 혼자서도 해요", tantrum: "삐지면 혼자서도 해요",
  rolldice: "“주사위 던져”는 말한 눈으로 떨어져요", painting: "그린 그림은 이젤에 남아요", gardening: "화분이 시간이 지나면 자라요"};

/* ── faces ────────────────────────────────────────────────── */
/** Every face in board.js FACES, named, by feeling. */
const FACE_PARTS = [
  {title: "기쁨", faces: {happy: "행복", laugh: "웃음", lol: "빵 터짐", giggle: "키득", chuckle: "킥킥", joyful: "기쁨 눈물", gleeful: "신남", cheerful: "명랑", delighted: "반가움",
    blissful: "행복 가득", thrilled: "짜릿", excited: "들뜸", sparkly: "반짝", triumphant: "해냈다", proud: "뿌듯", content: "흐뭇", relief: "휴", grateful: "고마움", hopeful: "기대",
    satisfied: "만족", teehee: "헤헤", tickled: "간질간질", cozy: "포근", aww: "아잉"}},
  {title: "사랑·부끄럼", faces: {love: "사랑", smitten: "반함", lovey: "하트 뿅", kiss: "쪽", dreamy: "꿈꾸는", shy: "부끄", bashful: "수줍", embarrassed: "민망", flustered: "허둥", sheepish: "머쓱", lookaway: "딴청", faraway: "아련"}},
  {title: "놀람", faces: {surprised: "놀람", shock: "충격", amazed: "감탄", awed: "우와", stunned: "얼음", speechless: "말문 막힘", eek: "으악", yikes: "이크", horrified: "기겁",
    panic: "당황", idea: "번뜩", wonder: "신기", bewildered: "어리둥절", scared: "무서워", uhoh: "어떡해"}},
  {title: "궁금·생각", faces: {curious: "궁금", nosy: "기웃", thinking: "생각 중", confused: "헷갈림", suspicious: "의심", skeptical: "갸웃", focused: "집중", determined: "결심",
    firedup: "불타오름", ponder: "골똘", concentrating: "몰두", sidelong: "곁눈질"}},
  {title: "슬픔", faces: {sad: "슬픔", teary: "글썽", cry: "엉엉", moved: "감동", heartbroken: "상심", gloomy: "우울", lonely: "외로움", sorry: "미안", pleading: "부탁해",
    sulky: "시무룩", puppy: "강아지 눈"}},
  {title: "화남", faces: {angry: "화남", fume: "씩씩", furious: "분노", grumpy: "뾰로통", pout: "삐침", annoyed: "짜증", shout: "버럭"}},
  {title: "장난·여유", faces: {wink: "윙크", cheeky: "메롱", playful: "장난기", smug: "으쓱", sly: "능청", devious: "꿍꿍이", sneaky: "살금", whistling: "휘파람",
    innocent: "시치미", sing: "노래", zen: "평온", peekaboo: "까꿍", squishy: "말랑", deadpan: "무표정"}},
  {title: "졸림·심심", faces: {yawn: "하품", drowsy: "꾸벅", sleepy: "졸림", snooze: "쿨쿨", sweetdream: "단꿈", bored: "심심", meh: "그저 그럼", blank: "멍",
    unimpressed: "시큰둥", nodding: "꾸벅꾸벅"}},
  {title: "몸 상태", faces: {dizzy: "어질", dazed: "멍멍", woozy: "비틀", ko: "기절", ouch: "아야", yum: "냠냠", full: "배부름", drooling: "군침", starving: "배고픔",
    blow: "후~", queasy: "울렁", overheated: "더워", chilly: "추워", nervous: "조마조마", anxious: "불안", cringe: "오글", awkward: "어색"}}];

/* ── touching it, and what it does by itself ──────────────── */
const TOUCH = [
  {icon: "👆", title: "한 번 톡", what: "깡총 뛰거나 젤리처럼 출렁하고 작은 말이나 이모지로 답해요."},
  {icon: "✌️", title: "두 번 톡", what: "퍼레와 대화 창이 열려요. 글로 이야기하고 사진도 보여 줄 수 있어요."},
  {icon: "💫", title: "여러 번 톡 (세 번 넘게)", what: "어질어질 — 눈이 빙글 돌고 비틀거리며 한마디 해요."},
  {icon: "🔄", title: "퍼레 둘레를 손가락으로 두 바퀴", what: "쓰다듬기 — 하트가 올라가고 손에 얼굴을 비벼요. 퍼레가 나를 더 좋아해요."},
  {icon: "🎙️", title: "길게 누르기", what: "음성 대화 — 퍼레가 듣고 말로 답해요. 대화하는 동안에도 평소처럼 움직이고 장난감과 놀아요."},
  {icon: "📍", title: "홈 화면 빈 곳을 톡", what: "부르기 — 오기도, 반쯤 와서 갸웃하기도, 싫다고 고개를 젓기도 해요. 같은 곳을 세 번 부르면 꼭 와요. 앱 줄 아래로는 내려오지 않아요."},
  {icon: "🧸", title: "장난감을 톡", what: "장난감마다 다르게 반응해요 (장난감 장)."},
  {icon: "🏐", title: "장난감을 멀리 던지기", what: "깜짝 놀라 날아가는 걸 눈으로 따라가고, 멈추면 걸어가서 주워 와요."},
  {icon: "📳", title: "휴대폰을 세게 흔들기", what: "어지러워서 비틀거려요."},
  {icon: "🗣️", title: "말로 시키기", what: "“고양이 귀 써 봐”, “주사위 꺼내 줘”, “춤춰 봐”, “아무 옷이나 입어”(알아서 골라요), “장난감 치워”(3분 동안 안 꺼내요). 입힌 옷은 두 시간 입어요."}];
const PHONE = [
  {icon: "🔌", title: "충전기를 꽂으면", what: "턱받이를 하고 밥을 먹어요. 방금 먹었으면 “나중에 줘”."},
  {icon: "🪫", title: "배터리가 20% 아래면", what: "밥 달라고 해요 (30분에 한 번까지)."},
  {icon: "🎵", title: "음악이 나오면", what: "춤추고 마이크를 들어요. 이어폰으로 들으면 헤드폰을 써요."},
  {icon: "🥵", title: "휴대폰이 뜨거우면", what: "땀을 흘려요."},
  {icon: "🐢", title: "절전 모드", what: "졸린 눈을 하고 담요를 덮어요."},
  {icon: "🌙", title: "방해 금지 모드", what: "수면 안대를 하고, 묻지 않으면 말하지 않아요."},
  {icon: "✈️", title: "비행기 모드", what: "고글을 써요."},
  {icon: "☔", title: "날씨·시간·날짜", what: "비 오면 우산, 천둥이면 먹구름, 밤엔 잠옷과 수면 모자. 평소엔 기본 모습이고 40분마다 열에 셋쯤 그날에 맞는 것을 한두 개 입어요 (의상 장의 ‘스스로’ 줄)."}];
const NEEDS = [
  {icon: "🥱", title: "심심함", what: "40분이면 차요 · 놀거나 춤추면 풀려요."},
  {icon: "🤾", title: "놀고 싶음", what: "45분이면 차요 · 장난감을 꺼내 놀아요."},
  {icon: "🔍", title: "궁금함", what: "1시간이면 차요 · 두리번거리고 갸웃해요."},
  {icon: "💌", title: "보고 싶음", what: "1시간 반이면 차요 · 인사하러 다가와요."},
  {icon: "😪", title: "졸림", what: "5시간이면 차요 (밤 10시~아침 7시엔 세 배 빨리) · 낮잠을 자요."},
  {icon: "🤫", title: "조용히 하기", what: "혼잣말에 두 번 대답이 없으면 10분 동안 조용해요. 만지면 다시 말해요."}];

/* ── drawing 퍼레 (board.js BUDDY, one piece at a time) ───── */
let TEMPLATE = null, uid = 0;
function template() {
  if (TEMPLATE) return TEMPLATE;
  const d = document.createElement("div"); d.innerHTML = BUDDY; TEMPLATE = d.firstElementChild; return TEMPLATE;
}
/** 퍼레 wearing only these pieces (the others taken out: the whole of it is 200 KB), with this face; its ids its own. */
function buddyPic(wear, face) {
  const svg = template().cloneNode(true), keep = new Set(wear || []);
  svg.querySelectorAll(".acc").forEach(n => { if (![...n.classList].some(c => keep.has(c))) n.remove(); });
  keep.forEach(w => svg.classList.add("w-" + w));
  if (face) { svg.classList.add(face); applyFace(svg, face); svg._fxOn = true; applyFace(svg, face); }
  // Ids made its own: a gradient of another picture (perhaps hidden) is not borrowed.
  const n = ++uid, map = {};
  svg.querySelectorAll("[id]").forEach(e => { map[e.id] = e.id + "-g" + n; e.id = map[e.id]; });
  svg.querySelectorAll("*").forEach(e => {
    for (const a of [...e.attributes]) {
      if (a.value.indexOf("url(#") >= 0) e.setAttribute(a.name, a.value.replace(/url\(#([^)]+)\)/g, (m, id) => "url(#" + (map[id] || id) + ")"));
      else if ((a.name === "href" || a.name === "xlink:href") && a.value[0] === "#" && map[a.value.slice(1)]) e.setAttribute(a.name, "#" + map[a.value.slice(1)]);
    }
  });
  svg.setAttribute("aria-hidden", "true");
  return svg;
}
/** Pictures drawn as they come into view (a few hundred at once would be megabytes of drawing). */
const seen = "IntersectionObserver" in window ? new IntersectionObserver(es => es.forEach(e => {
  if (!e.isIntersecting) return; seen.unobserve(e.target); fill(e.target);
}), {rootMargin: "240px 0px"}) : null;
function fill(box) {
  if (box.firstChild) return;
  const wear = box.dataset.wear ? box.dataset.wear.split(" ") : [], face = box.dataset.face || "";
  box.appendChild(buddyPic(wear, face));
}
function picBox(wear, face) {
  const box = document.createElement("div"); box.className = "g-pic";
  if (wear && wear.length) box.dataset.wear = wear.join(" ");
  if (face) box.dataset.face = face;
  if (seen) seen.observe(box); else fill(box);
  return box;
}

/* ── the words ───────────────────────────────────────────── */
const namesOf = (kind, id) => (GUIDE[kind] && GUIDE[kind][id]) || [];
const nameOf = (kind, id) => namesOf(kind, id)[0] || id;
/** The last syllable has a final consonant (for 을/를, 이/가). */
const batchim = w => { const c = (w || "").trim().slice(-1).charCodeAt(0); return c >= 0xac00 && c <= 0xd7a3 && (c - 0xac00) % 28 > 0; };

/* ── building the book ───────────────────────────────────── */
const ENTRIES = [];
function entry(o) { ENTRIES.push(o); return o; }
function section(parent, title, count, note) {
  const s = document.createElement("section"); s.className = "g-part";
  s.innerHTML = '<h3>' + escG(title) + ' <span class="g-n">' + count + '</span></h3>' + (note ? '<p class="g-note">' + escG(note) + '</p>' : "");
  parent.appendChild(s); return s;
}
function grid(parent, cls) { const g = document.createElement("div"); g.className = "g-grid" + (cls ? " g-" + cls : ""); parent.appendChild(g); return g; }
function card(g, e) {
  const b = document.createElement("button"); b.className = "g-card"; b.type = "button";
  if (e.pic) b.appendChild(e.pic); else { const i = document.createElement("div"); i.className = "g-emoji"; i.textContent = e.icon || "✨"; b.appendChild(i); }
  const t = document.createElement("div"); t.className = "g-t"; t.textContent = e.name; b.appendChild(t);
  if (e.tag) { const s = document.createElement("div"); s.className = "g-s"; s.textContent = e.tag; b.appendChild(s); }
  b.setAttribute("aria-label", e.name + (e.tag ? ", " + e.tag : ""));
  b.addEventListener("click", () => open(e));
  e.el = b; g.appendChild(b);
}
function rows(parent, list) {
  const ul = document.createElement("div"); ul.className = "g-rows";
  list.forEach(r => { const d = document.createElement("div"); d.className = "g-row"; d.innerHTML = '<span class="g-ri">' + r.icon + '</span><div><b>' + escG(r.title) + '</b><p>' + escG(r.what) + '</p></div>'; ul.appendChild(d); });
  parent.appendChild(ul);
}
function chapter(id, title, lead) {
  const c = document.createElement("article"); c.className = "g-chapter"; c.id = "ch-" + id;
  c.innerHTML = '<h2>' + escG(title) + '</h2>' + (lead ? '<p class="g-lead">' + escG(lead) + '</p>' : "");
  $g("#book").appendChild(c); return c;
}

function build() {
  // 반응
  const touch = chapter("touch", "반응", "퍼레를 만지거나 휴대폰이 바뀌면 이렇게 해요.");
  section(touch, "만지기", TOUCH.length); rows(touch, TOUCH);
  section(touch, "휴대폰에 따라", PHONE.length); rows(touch, PHONE);
  // 의상, 손에 드는 것
  const chapters = {wear: chapter("wear", "의상", "머리부터 통째 옷까지 · 눌러서 입혀 볼 수 있어요."), hold: chapter("hold", "손에 드는 것", "먹을 것, 꽃, 물건, 놀이 도구 · 팔은 그대로 몸에 붙이고 들어요.")};
  const playsWith = {}; for (const p in PROPS_OF) PROPS_OF[p].forEach(w => (playsWith[w] = playsWith[w] || []).push(p));
  WEAR_PARTS.forEach(part => {
    const s = section(chapters[part.chapter], part.title, part.ids.length, part.note), g = grid(s);
    part.ids.forEach(id => {
      const name = nameOf("clothes", id), plays = (playsWith[id] || []).map(p => nameOf("plays", p));
      card(g, entry({kind: "clothes", id, name, aka: namesOf("clothes", id).slice(1), pic: picBox([id]), tag: XMAS.has(id) ? "🎄" : AUTO[id] ? "스스로도" : "",
        say: [name + " " + part.verb, name + (batchim(name) ? "을" : "를") + " " + (part.verb === "입어 봐" ? "입어 줘" : part.verb === "들어 봐" ? "들어 줘" : "해 줘")],
        auto: AUTO[id] || "", plays, part: part.title, call: {wear: [id]}}));
    });
  });
  // 장난감
  const toys = chapter("toys", "장난감", "꺼내 달라고 하면 바닥에 나와요 · “장난감 치워”하면 다 넣어요.");
  TOY_PARTS.forEach(part => {
    const ids = Object.keys(part.ids), s = section(toys, part.title, ids.length, part.note), g = grid(s, "small");
    ids.forEach(id => {
      const name = nameOf("toys", id), [icon, what] = part.ids[id];
      card(g, entry({kind: "toys", id, name, aka: namesOf("toys", id).slice(1), icon, what, say: [name + " 꺼내 줘", name + " 갖고 놀자"], part: part.title, call: {toy: id}}));
    });
  });
  // 놀이
  const plays = chapter("plays", "놀이", "퍼레가 혼자서도 하고, 말로 시키면 해요 · 같이 하자고 하면 판을 열어 줘요.");
  PLAY_PARTS.forEach(part => {
    const s = section(plays, part.title, part.ids.length, part.note), g = grid(s, "chips");
    part.ids.forEach(id => {
      const name = nameOf("plays", id), props = PROPS_OF[id] || [];
      card(g, entry({kind: "plays", id, name, aka: namesOf("plays", id).slice(1), icon: part.icon, pic: props.length ? picBox(props) : null,
        props: props.map(w => nameOf("clothes", w)), say: [name + " 해 봐", "같이 " + name + " 하자"], auto: PLAY_NOTE[id] || "", part: part.title, call: {play: id}}));
    });
  });
  // 표정
  const faces = chapter("faces", "표정", "퍼레의 눈은 늘 그 길쭉한 눈 그대로 · 눈썹·입·볼로 마음을 보여요.");
  FACE_PARTS.forEach(part => {
    const ids = Object.keys(part.faces), s = section(faces, part.title, ids.length), g = grid(s);
    ids.forEach(id => card(g, entry({kind: "faces", id, name: part.faces[id], pic: picBox([], id), part: part.title})));
  });
  // 스스로
  const self = chapter("self", "스스로 하는 일", "다섯 가지 마음이 시간이 지나면 차고, 퍼레는 그걸 풀어 줄 일을 골라서 해요.");
  section(self, "마음 (욕구)", NEEDS.length); rows(self, NEEDS);
  const auto = Object.keys(AUTO);
  const s = section(self, "스스로 입는 것", auto.length, "평소엔 기본 모습 · 이유가 있을 때만 입어요"), g = grid(s, "small");
  auto.forEach(id => { const e = ENTRIES.find(x => x.kind === "clothes" && x.id === id); if (e) card(g, Object.assign({}, e, {pic: picBox([id]), tag: AUTO[id], el: null})); });

  // the table of contents and the count line
  const counts = {touch: TOUCH.length + PHONE.length, wear: count("wear"), hold: count("hold"), toys: TOY_PARTS.reduce((n, p) => n + Object.keys(p.ids).length, 0),
    plays: PLAY_PARTS.reduce((n, p) => n + p.ids.length, 0), faces: FACE_PARTS.reduce((n, p) => n + Object.keys(p.faces).length, 0), self: NEEDS.length + auto.length};
  const NAV = [["touch", "반응"], ["wear", "의상"], ["hold", "손에 드는 것"], ["toys", "장난감"], ["plays", "놀이"], ["faces", "표정"], ["self", "스스로"]];
  $g("#nav").innerHTML = NAV.map(([id, t]) => '<button type="button" data-go="' + id + '">' + escG(t) + ' <span>' + counts[id] + '</span></button>').join("");
  $g("#total").textContent = "의상 " + counts.wear + " · 소품 " + counts.hold + " · 장난감 " + counts.toys + " · 놀이 " + counts.plays + " · 표정 " + counts.faces;
}
function count(ch) { return WEAR_PARTS.filter(p => p.chapter === ch).reduce((n, p) => n + p.ids.length, 0); }

/* ── an entry's card ─────────────────────────────────────── */
function open(e) {
  const box = $g("#detail"), inner = $g("#detail .g-body");
  inner.innerHTML = "";
  const top = document.createElement("div"); top.className = "g-dtop";
  if (e.kind === "clothes" || (e.kind === "plays" && e.props && e.props.length)) top.appendChild(buddyPic(e.kind === "clothes" ? [e.id] : PROPS_OF[e.id], ""));
  else if (e.kind === "faces") top.appendChild(buddyPic([], e.id));
  else { const i = document.createElement("div"); i.className = "g-emoji g-big"; i.textContent = e.icon || "✨"; top.appendChild(i); }
  const h = document.createElement("div"); h.className = "g-dh";
  h.innerHTML = '<div class="g-dpart">' + escG(e.part || "") + '</div><h4>' + escG(e.name) + '</h4>' + (e.aka && e.aka.length ? '<div class="g-aka">' + escG(e.aka.join(" · ")) + '</div>' : "");
  top.appendChild(h); inner.appendChild(top);
  const lines = [];
  if (e.what) lines.push(["무엇", e.what]);
  if (e.say && e.say.length) lines.push(["이렇게 말해요", e.say.map(x => "“" + x + "”").join("  ")]);
  if (e.props && e.props.length) lines.push(["드는 것", e.props.join(" · ")]);
  if (e.plays && e.plays.length) lines.push(["이 놀이 때 들어요", e.plays.join(" · ")]);
  if (e.auto) lines.push(["스스로", e.auto]);
  if (e.kind === "faces") lines.push(["언제", "말과 상황에 맞춰 지어요 · 말풍선의 끝(! ?)과 내용이 표정을 불러요"]);
  lines.forEach(([k, v]) => { const p = document.createElement("p"); p.className = "g-dl"; p.innerHTML = '<b>' + escG(k) + '</b>' + escG(v); inner.appendChild(p); });
  if (e.call) {
    const go = document.createElement("button"); go.type = "button"; go.className = "g-go";
    go.textContent = e.kind === "clothes" ? "퍼레에게 입혀 보기" : e.kind === "toys" ? "장난감 꺼내 주기" : "퍼레에게 시키기";
    go.addEventListener("click", () => ask(e)); inner.appendChild(go);
  }
  box.hidden = false; box.classList.add("g-on");
  $g("#detail .g-x").focus();
}
function closeDetail() { const box = $g("#detail"); box.classList.remove("g-on"); box.hidden = true; }
function ask(e) {
  let where = "";
  try { where = window.GuideApp ? window.GuideApp.ask(JSON.stringify(e.call)) : ""; } catch (err) { where = ""; }
  toast(where === "now" ? "홈 화면의 퍼레가 했어요" : where === "later" ? "홈 화면으로 가면 퍼레가 해요" : "지금은 시킬 수 없어요");
}
let toastT = 0;
function toast(t) { const el = $g("#toast"); el.textContent = t; el.classList.add("g-on"); clearTimeout(toastT); toastT = setTimeout(() => el.classList.remove("g-on"), 2200); }

/* ── search and the table of contents ────────────────────── */
function search(q) {
  const s = q.trim().replace(/\s+/g, "");
  let shown = 0;
  document.querySelectorAll(".g-chapter").forEach(c => {
    let any = false;
    c.querySelectorAll(".g-part").forEach(p => {
      const cards = p.querySelectorAll(".g-card"); if (!cards.length) { p.hidden = !!s; return; }
      let n = 0;
      cards.forEach(b => { const e = ENTRIES.find(x => x.el === b), hit = !s || (e && [e.name].concat(e.aka || []).some(w => w.replace(/\s+/g, "").indexOf(s) >= 0)); b.hidden = !hit; if (hit) n++; });
      p.hidden = n === 0; if (n) any = true; shown += s ? n : 0;
    });
    c.querySelectorAll(".g-rows").forEach(r => { r.hidden = !!s; });
    c.hidden = !!s && !any;
  });
  $g("#found").textContent = s ? (shown ? shown + "개 찾았어요" : "없어요 · 다른 말로 찾아 보세요") : "";
}
function wire() {
  $g("#nav").addEventListener("click", ev => {
    const b = ev.target.closest("[data-go]"); if (!b) return;
    const c = $g("#ch-" + b.dataset.go); if (c) window.scrollTo({top: c.offsetTop - $g("header").offsetHeight - 4, behavior: "instant"});
  });
  $g("#q").addEventListener("input", ev => search(ev.target.value));
  $g("#detail .g-x").addEventListener("click", closeDetail);
  $g("#detail").addEventListener("click", ev => { if (ev.target.id === "detail") closeDetail(); });
  addEventListener("keydown", ev => { if (ev.key === "Escape") closeDetail(); });
  // the chapter in view, marked in the table of contents
  const marks = () => {
    const y = window.scrollY + $g("header").offsetHeight + 24; let at = "touch";
    document.querySelectorAll(".g-chapter").forEach(c => { if (!c.hidden && c.offsetTop <= y) at = c.id.slice(3); });
    document.querySelectorAll("#nav button").forEach(b => b.classList.toggle("g-on", b.dataset.go === at));
  };
  addEventListener("scroll", marks, {passive: true}); marks();
}
/** The app's back: an open card closes first (true), else the page lets the screen go. */
window.guideBack = () => { if (!$g("#detail").hidden) { closeDetail(); return true; } return false; };
window.guideBook = {entries: () => ENTRIES, WEAR_PARTS, TOY_PARTS, PLAY_PARTS, FACE_PARTS, AUTO, PROPS_OF, open, search, buddyPic};
build(); wire();
