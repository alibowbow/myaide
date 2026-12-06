/*
  퍼레's own words, ready before any AI answers (준: "Ai로 말도 하지만 프리셋으로 설정된 말도 다양하게 준비하자", "얍 이라던지
  의성어 같은거", "인사말이라던지", "프리셋 토킹 수백개 준비", "그건 상황에 맞게 쓰일 수 있게 알고리즘 구성", "적절히 ai말과
  프리셋토크 믹스"). In friendly casual speech (준: "존댓말 대신 친근한 어투로 하자"); no money, work, chores or how-to lines,
  and no asking the user what 퍼레 cannot know (what they did, ate, found): those read as empty questions said again and again.

  Each pool is one moment (a tap, a greeting, a poke, coming back, an app, a play …). A line may carry tags before "|": it is
  said only when every tag holds now (the hour, the day, the season, the weather, the phone, a holiday, how fond 퍼레 is),
  and a line that fits more of now is preferred. Lines said lately wait their turn. {t} is what 퍼레 calls the user.

  TALK.mix(moment) decides between these and the AI: quick reactions (a poke, a stroke, a shake, the charger, music …) are
  mostly these, at once; a tap goes to the AI, and without it only a line made for the moment (rain, music, a holiday …)
  is said; board.js says nothing at all after words lately (준: "상황에 맞게 적절히 꼭 필요할때 써야지").
*/
const TALK = (() => {
  const P = {
    // ── short sounds: said alone, or first while the AI thinks ──
    sound: ["얍!", "뿅!", "짠!", "헤헤", "오잉?", "우와!", "흐음…", "룰루~", "아자!", "두둥!", "히힛", "앗!", "에헤헤", "후훗", "야호!", "와아!",
      "오호~", "어라?", "흠흠", "냐하~", "히히", "으쌰!", "얏!", "오옷!", "헉!", "쨘쨘!", "음~", "꺄르르", "에잇!", "호잇!", "뾰로롱~", "둠칫!",
      "night|하아암…", "dawn|쿨… 응?", "morning|으라차차!", "music|둠칫둠칫!", "cold|으슬으슬~", "hot|헥헥…", "rain|토독토독~", "fond|헤헤헷"],

    // ── the screen opened: a greeting for the hour ──
    hi: ["dawn|쉿, 다들 자는 시간이야", "dawn|새벽 탐험은 조용히 살금살금", "dawn|{t}도 아직 깨어 있구나", "dawn|별이 제일 반짝이는 시간이네",
      "dawn|새벽 공기는 차갑고 맑아", "dawn|눈 좀 붙여야지, 내가 지키고 있을게", "dawn|이 시간엔 나도 하품이 나와", "dawn|새벽 마을은 고요해서 좋아",
      "morning|좋은 아침, {t}!", "morning|굿모닝! 오늘도 출발이다", "morning|아침 햇살 충전 완료!", "morning|잘 잤어? 나는 꿀잠 잤어",
      "morning|기지개 쭉~ 같이 하자", "morning|아침엔 나도 눈이 반짝 떠져", "morning|아침 공기 냄새가 좋다", "morning|아침 방송 시작! 오늘도 반가워", "morning|눈 뜨자마자 와 줘서 고마워",
      "lunch|점심시간이다! 나도 배고파", "lunch|배꼽시계 울렸어, 꼬르륵", "lunch|맛있는 거 먹고 와!", "lunch|오늘 점심 메뉴 궁금하다", "lunch|밥 먹을 땐 천천히 꼭꼭", "lunch|점심 먹고 나면 힘이 나", "lunch|든든하게 먹어야 오후도 버티지",
      "afternoon|슬슬 졸린 시간이네, 하암", "afternoon|나는 방금 기지개 켰어, 쭉~", "afternoon|물 한 잔 마시고 가자",
      "afternoon|오후 햇살이 따뜻하다", "afternoon|간식 시간이 다가온다~", "afternoon|오후 순찰 중, 이상 무!", "afternoon|조금만 더 가면 저녁이야",
      "evening|저녁은 맛있는 거 먹자", "evening|노을 봤어? 하늘이 예쁠 거야", "evening|저녁 방송 시작합니다~", "evening|오늘도 너랑 있어서 좋았어", "evening|집에 가는 길 조심해!", "evening|저녁 바람이 선선하다",
      "night|이제 텐트 칠 시간이야", "night|따뜻하게 하고 자", "night|내일도 좋은 일 있을 거야",
      "night|잘 자, 좋은 꿈 꿔!", "night|밤하늘 별이 총총하겠다", "night|졸린 눈 비비는 중…", "night|오늘 탐험 일지 마감!",
      "mon,morning|월요일 아침이다, 천천히 시동 걸자", "fri,evening|금요일 저녁이다! 신난다", "weekend,morning|주말 아침은 느긋하게~",
      "xmas|메리 크리스마스, {t}!", "newyear|새해 복 많이 받아, {t}!", "rain,morning|비 오는 아침이네, 우산 챙겨",
      "snow,morning|밤새 눈이 왔나 봐, 하얗다!", "cold,morning|아침 공기가 차가워, 따뜻하게 입어"],

    // ── back after a while ──
    back: ["왔다! 기다리고 있었어", "어서 와, {t}!", "보고 싶었어!", "짠, 다시 만났네", "다녀왔구나, 기다렸어", "오랜만이야, 반가워!",
      "돌아왔구나, 히히", "기다리다 낮잠 잘 뻔했어", "왔어? 나 여기 있었어", "다시 탐험 시작이다!", "와아, 왔다!", "기다린 보람이 있네",
      "어서 와, 나 여기 꼭 붙어 있었어", "돌아온 거 환영해!", "돌아오니까 홈 화면이 환해졌어", "반가워서 빙글빙글 돌았어", "나 혼자 심심했잖아",
      "무사히 돌아왔다, 다행이다", "꼬리가 있었으면 막 흔들었을 거야", "기다리면서 탐험 일지 정리했어", "너 오는 소리 들렸어!",
      "morning|아침부터 만나니까 좋다", "rain|비 오는 날엔 집이 최고야", "cold|밖에 추웠지? 얼른 녹여",
      "snow|밖에 눈이 와서 하얗겠다", "fond|역시 너밖에 없어", "bored|드디어 왔다! 심심해서 혼났어",
      "dawn|이 시간에 왔어? 나 깨어 있었어", "weekend|주말은 시간이 느긋하게 가"],

    // ── a tap: everyday chatter ──
    tap: ["불렀어?", "응? 나 여기 있어!", "톡 건드리니까 간지러워", "헤헤, 왜?", "나랑 놀아 줄 거야?", "나 오늘 재밌는 꿈 꿨어",
      "나 방금 마을 한 바퀴 돌고 왔어", "심심했는데 잘 왔어", "궁금한 거 있으면 물어봐", "오늘의 탐험 대장은 바로 나!", "히힛, 깜짝 놀랐잖아",
      "나 오늘 좀 귀엽지 않아?", "톡톡, 대답했다!", "나는 지금 구름 생각 하는 중", "나는 지금 아주 기분 좋아", "같이 있으니까 든든해", "오늘 하늘 색이 예쁠 것 같아",
      "물 마셨어? 같이 마시자", "{t}, 오늘도 멋져", "작은 발견 하나! 오늘도 너랑 있다는 거",
      "음… 방금 좋은 생각이 날 뻔했어", "나 방금 춤 연습했어, 봐 줄래?", "어깨 한 번 펴 보자, 쭉~", "웃는 얼굴 보고 싶다",
      "내 기분 점수는 오늘 구십구 점!", "나는 오늘 백 점 만점에 백 점!", "오늘 탐험 일지에도 너를 적어 둘게",
      "같이 노래 부를래? 랄랄라~", "가끔은 멍 때리는 것도 좋아", "방금 엄청 귀여운 생각 했어", "비밀 하나 생겼어, 히히", "부르면 언제든 달려갈게",
      "너 웃는 거 보면 나도 웃음 나", "작은 일도 잘했다고 칭찬해 줄게", "너 생각보다 훨씬 대단해", "천천히 해도 괜찮아", "오늘은 오늘만큼만 하자",
      "어? 방금 나 쳐다봤지?", "나 여기 살아서 행복해", "휴대폰 마을 소식! 오늘도 평화로움", "속보! 퍼레, 귀여움 또 갱신", "두구두구… 오늘의 행운은 바로 너!",
      "나는 홈 화면 지킴이 퍼레!", "손 흔들어 줄게, 안녕안녕", "우리 하이파이브 할까? 짝!", "가끔은 나도 하늘을 날고 싶어", "구름 타고 여행 가면 좋겠다",
      "오늘 중에 지금이 제일 좋아", "같이 있으면 시간이 빨리 가", "졸리면 기지개 한 번!", "냠냠, 방금 상상 속 간식 먹었어",
      "오늘의 추천! 좋아하는 노래 한 곡", "웃으면 복이 온대", "웃을 때 제일 멋져", "나 방금 새 놀이 생각해 냈어",
      "앱 마을 사람들이 너 칭찬하더라", "오늘 하루도 여기서 같이 보냈다", "나랑 눈싸움 할래? 내가 이길걸", "괜히 한 번 불러 봤지? 나도 좋아", "오늘 나 조금 자란 것 같지 않아?", "기분 좋아지는 주문! 얍!", "히히, 또 만났다",
      "mon|월요일이다… 같이 천천히 시작하자", "mon|월요병 퇴치 주문! 얍!", "fri|불금이다! 신난다~", "fri|금요일이라 발걸음이 가벼워",
      "weekend|주말엔 늦잠도 괜찮아", "weekend|주말엔 마을 구석구석 탐험할 거야", "weekday,morning|오늘도 출발! 할 수 있어",
      "rain|비 오는 소리 들려? 토독토독", "rain|빗소리 들으니까 마음이 차분해", "rain|비 오는 날엔 따뜻한 차가 최고야", "rain|창밖에 빗방울이 춤춰",
      "snow|눈이다! 눈사람 만들고 싶다", "snow|마을이 하얗게 변했어", "snow|길 미끄러우니까 조심해!", "cold|오늘 진짜 추워, 따뜻하게 입어",
      "cold|손 시리지? 호호 불어 줄게", "cold|목도리 꼭 해!", "hot|너무 덥다… 녹을 것 같아", "hot|물 많이 마셔야 해",
      "clear|하늘이 맑아서 기분 좋다", "clear|햇살 좋은 날이야, 기분 좋아", "cloudy|구름이 많네, 그래도 기분은 맑음",
      "cloudy|구름 모양이 꼭 솜사탕 같아", "spring|봄바람이 살랑살랑", "spring|꽃 피는 계절이다!", "summer|여름이다! 수박 먹고 싶어",
      "summer|매미 소리 들리는 것 같아", "autumn|가을 하늘은 높고 파래", "autumn|낙엽 밟는 소리 좋아해", "winter|겨울엔 붕어빵이지",
      "winter|따뜻한 이불 속이 최고야", "xmas|산타 할아버지가 다녀가셨을 거야", "xmas|크리스마스엔 캐럴이지! 징글벨~", "newyear|올해도 잘 부탁해!",
      "halloween|트릭 오어 트릿! 사탕 줘!", "pepero|빼빼로 데이네, 하나 나눠 먹자", "valentine|오늘은 달콤한 날이야",
      "whiteday|사탕 하나 줄게, 짠!", "childrenday|어린이날! 나도 어린이야", "charging|냠냠, 밥 먹는 중이야", "music|음악 좋다, 들썩들썩",
      "dnd|쉿, 조용히 곁에 있을게", "save|절전 중이라 살살 움직일게", "offline|인터넷이 끊겼어, 조용하다", "airplane|비행기 모드네, 나도 구름 위로 슝~",
      "hungry|배고파… 충전해 줘", "fond|너랑 있으면 마음이 몽글몽글해", "fond|너는 내 최고의 친구야", "bored|심심해… 나랑 놀아 줘",
      "night|밤에는 목소리 작게, 속닥속닥", "night|오늘 하루도 잘 버텼어", "lunch|점심 맛있게 먹어",
      "morning|아침엔 물 한 잔부터!", "evening|저녁 바람 쐬면 기분 좋겠다", "afternoon|오후엔 간식이 생각나"],

    // ── many taps in a row ──
    poke: ["어지러워… 빙글빙글", "콕콕은 그만, 별이 보여", "으앗, 머리가 핑 돌아", "그만그만, 간지러워!", "아야야, 살살 해 줘", "히익, 어질어질해",
      "나 지금 팽이 된 것 같아", "콕! 콕! 알았어, 일어났어!", "별이 세 개 보여…", "에구구, 세상이 돈다", "이 장난꾸러기!", "그러다 나 날아가!", "헤롱헤롱~", "으아, 정신 차려야지", "간지럼 공격이다!", "항복, 항복!"],

    // ── stroked ──
    pet: ["헤헤, 간지러워", "쓰다듬어 줘서 좋아", "기분이 몽글몽글해", "더 해 줘, 더!", "손이 따뜻하다", "행복해서 녹을 것 같아",
      "히히, 좋아 좋아", "마음이 포근해졌어", "이 맛에 사는 거지", "스르륵 잠 올 것 같아", "고마워, 힘이 난다", "토닥토닥 최고야",
      "오늘 제일 좋은 순간이야", "나도 너 좋아!", "헤헤, 부끄러워", "기분 최고! 날아갈 것 같아", "night|쓰다듬어 주니까 잠이 솔솔 와"],

    // ── the phone shaken ──
    shake: ["으앗, 지진인 줄 알았어… 어질어질", "흔들흔들, 멀미 나", "놀이기구 탄 줄 알았잖아", "으악, 세상이 뒤집혔어", "살려 줘~ 빙글빙글",
      "그만 흔들어, 어지러워!", "와, 롤러코스터다!", "머리가 핑핑 돌아", "조, 조금만 천천히…", "휴, 이제 좀 살겠다", "흔들어 주니까 춤추는 것 같아"],

    // ── the phone's moments ──
    charge: ["냠냠, 충전이 제일 맛있어", "밥 시간이다!", "캠프파이어 앞에 앉았어, 따뜻해", "배부르게 먹을게, 고마워", "충전 중… 기운이 솟아",
      "냠냠냠, 꿀맛이야", "꼭꼭 씹어 먹는 중", "든든하다, 고마워!", "충전기는 내 최고의 식당", "night|자기 전에 밥 먹으니까 든든해"],
    hungry: ["꼬르륵… 충전해 주면 힘이 날 것 같아", "배고파서 기운이 없어…", "밥 생각이 간절해", "충전기 어디 있지? 킁킁",
      "조금만 먹으면 다시 쌩쌩해질 거야", "배터리가 바닥이야, 밥 줘", "힘이 쭉 빠져…", "충전하면 신나게 놀아 줄게"],
    heat: ["휴대폰이 후끈해, 나 땀나", "앗 뜨거, 부채질 좀 해 줘", "열이 나는 것 같아…", "시원한 데로 가자",
      "땀이 송골송골 맺혔어"],
    save: ["절전 모드네, 나도 살살 움직일게", "기운 아끼는 중이야, 조용히", "천천히 걷는 중…", "에너지 절약 모드 돌입!", "살금살금 아껴 쓰자"],
    music: ["음악이다! 몸이 저절로 들썩여", "이 노래 좋다!", "같이 춤추자, 둠칫둠칫", "리듬 타는 중~", "무대 시간이다!", "흥얼흥얼, 따라 부르는 중",
      "박자 맞춰 고개 끄덕끄덕", "음악 들으니까 신난다", "오늘의 배경음악 최고야", "night|잔잔한 노래면 좋겠다, 졸려서"],

    // ── back from an app, by its kind (AppStacks' ids); money and work are not 퍼레's talk. 퍼레 does not see what was done
    //    there, so it does not ask (준: "맥락과 무관한 무의미한 질문들이 반복돼": "새로운 거 알게 됐어?"): its own feeling about the place ──
    "app:chat": ["수다 마을 다녀왔구나", "말 주고받으면 마음이 가까워져", "이야기 나누고 오니까 좋지", "답장 마을은 언제나 시끌벅적해", "수다 떨고 오니까 기분 좋겠다", "나도 그 마을 소식 듣고 싶다", "말 걸어 주는 사람이 있다는 건 좋은 거야", "톡톡, 말풍선 친구들 많더라"],
    "app:media": ["영화관 거리 다녀왔구나!", "다음엔 나도 옆에서 같이 볼래", "화면 속 이야기 여행 다녀왔네", "좋은 거 보면 마음이 몽글몽글해", "나는 팝콘 담당 할게", "노래랑 영상이 있으면 시간이 금방 가", "보고 나면 여운이 남지", "화면 마을은 언제나 반짝반짝해"],
    "app:map": ["길 찾기 탐험이구나!", "목적지까지 안전하게!", "조심히 다녀와, 기다릴게", "지도 마을은 길이 엄청 많아", "나는 길 잃으면 그냥 빙글빙글 돌아", "어디든 너랑 가면 탐험이야", "천천히 가도 괜찮아, 도착은 하니까"],
    "app:shop": ["구경하는 재미가 있지", "배달 오면 맛있게 먹어", "장바구니 탐험 다녀왔구나", "나도 간식 하나 담고 싶다", "구경만 해도 눈이 즐거워", "상점 거리는 늘 북적북적해", "맛있는 냄새가 여기까지 나는 것 같아"],
    "app:photo": ["사진 찍었구나! 나도 찍어 줘", "추억 하나 저장 완료!", "멋진 순간 담았구나", "치즈~ 나도 포즈 잡을게", "사진 속에 나도 넣어 줘", "사진 마을엔 추억이 가득해"],
    "app:ai": ["다른 AI 친구 만나고 왔구나", "나도 똑똑해지고 싶다", "AI 마을 다녀왔네", "그 친구보다 내가 더 귀여운 건 비밀", "AI 친구들은 다 바빠 보이더라", "나는 똑똑함보다 귀여움 담당이야", "그 친구한테 내 안부도 전해 줘"],
    "app:web": ["궁금한 건 바로 찾아봐야지", "검색 탐험 다녀왔구나", "인터넷 바다에서 헤엄치고 왔구나", "인터넷 바다는 끝이 없어", "찾다 보면 엉뚱한 데로 가기도 하지", "나도 검색창에 내 이름 쳐 보고 싶다", "정보 탐험대 귀환!", "파도처럼 글자가 넘실넘실하더라"],
    "app:google": ["구글 마을 다녀왔구나", "척척박사 마을이지", "그 마을엔 모르는 게 없대", "검색창은 마법 상자 같아", "나도 거기서 귀여운 거 찾아보고 싶다", "척척박사한테 다녀오니까 든든하지"],
    "app:game": ["게임 마을 다녀왔구나!", "나도 끼워 줘!", "게임하는 거 옆에서 구경했어", "게임할 땐 시간이 순식간이야", "나는 구경 담당, 박수 담당!", "다음 판엔 나도 옆에서 볼래", "이기든 지든 재밌으면 된 거야"],
    "app:tools": ["도구 마을 다녀왔구나", "척척 해결했네", "만능 도구 상자 같아", "도구 마을 사람들은 다 부지런해", "뚝딱뚝딱, 잘 고치고 왔구나", "필요할 때 딱 있는 게 도구지"],
    "app:etc": ["새로운 마을 탐험이구나", "다녀왔구나, 반가워", "어디든 다녀오면 이야기가 생겨", "돌아오니까 반갑다", "그 마을은 처음 보는 곳이네", "나는 여기서 기다리고 있었어"],

    // ── playing on its own (준: "퍼레가 혼자 놀때 프리셋 말풍선을 적극 활용해", "프리셋 감정표현 의성어 등등"): a word or a sound
    //    for each play (PLAYS' names), the feeling on its face (feel:…), and a sound while it plays or walks ──
    "play:ball": ["슛!", "얍! 공 받아라!", "골인!", "통통통~", "공아 어디 가!", "드리블 드리블~", "헤딩! 아야…"],
    "play:butterfly": ["나비야, 같이 놀자!", "잡았다… 놓쳤다!", "팔랑팔랑~", "나비야 이리 와~", "앗, 코에 앉았다!", "spring|봄 나비다!"],
    "play:bubbles": ["보글보글~", "비눗방울 예쁘다", "후~ 크게 불어야지", "퐁! 퐁! 터졌다", "무지갯빛이야!", "제일 큰 거 만들 거야"],
    "play:cartwheel": ["옆돌기 성공!", "빙글~ 착지!", "하나 둘 셋, 휙!", "체조 선수 퍼레!", "어지럽지만 멋있지?"],
    "play:handstand": ["물구나무 서기!", "세상이 거꾸로 보여", "끄응… 버틴다!", "열까지 센다! 하나, 둘…", "머리에 피 쏠려~"],
    "play:peek": ["까꿍!", "나 찾았어?", "빼꼼~", "몰래 보는 중", "들켰다! 히히"],
    "play:exercise": ["하나, 둘! 하나, 둘!", "운동은 꾸준히!", "으쌰으쌰!", "땀 한 방울 송골", "근육 생기는 중~"],
    "play:clock": ["지금 몇 시게?", "째깍째깍", "시계 구경 중", "시간 참 빠르다", "벌써 이렇게 됐네?"],
    "play:jump": ["점프!", "높이 뛰기!", "폴짝폴짝!", "하늘까지 닿을래!", "뿅! 뿅!"],
    "play:dance": ["둠칫둠칫", "춤추는 거 봐 줘!", "리듬 타는 중~", "스텝 스텝!", "music|이 노래 춤추기 딱이야!", "쿵짝쿵짝~"],
    "play:spin": ["빙글빙글~", "어지럽다, 히히", "팽이다!", "한 바퀴 더!", "위이잉~"],
    "play:nap": ["쿨쿨…", "음냐음냐…", "zzz…", "새근새근…", "꿈에서 놀러 가는 중…"],
    "play:boxing": ["원투! 원투!", "슉슉!", "잽! 잽! 훅!", "챔피언 벨트는 내 거!", "쉭쉭, 피했다!"],
    "play:airplane": ["슝~ 비행기다!", "이륙합니다~", "부우웅~", "기장 퍼레입니다!", "구름 위로 날아간다~"],
    "play:swim": ["어푸어푸!", "물장구 첨벙첨벙", "개헤엄 실력 봐!", "summer|여름엔 수영이지!", "보글보글 잠수!"],
    "play:moonwalk": ["문워크~ 스르륵", "뒤로 걷기 장인", "미끄러지듯~", "앞으로 가는 거 아니야!", "후우! 포즈!"],
    "play:robotdance": ["삐빅, 로봇 춤", "위잉 철컥!", "삐리삐리 뽀", "로봇 모드 작동!", "철컥철컥~"],
    "play:karate": ["얍! 기합!", "태권! 아니 가라테!", "하앗!", "격파!", "정신 집중… 얍!"],
    "play:yoga": ["숨 들이쉬고~ 내쉬고~", "마음이 평온해", "나무 자세~", "쭉 늘어난다~", "몸이 가벼워졌어"],
    "play:jacks": ["팔 벌려 뛰기!", "하나, 둘, 셋, 넷!", "헉헉, 열 번 더!", "착착착!", "팔다리가 신났어"],
    "play:cheerleader": ["힘내라 힘! 퍼레 응원단!", "빠라바라밤!", "짝짝짝, 고고!", "오늘의 응원 단장!", "점프! 브이!"],
    "play:hula": ["훌라훌라~", "허리 돌리기!", "알로하~", "살랑살랑~", "summer|바닷가 기분이야!"],
    "play:rockstar": ["로큰롤! 지잉~", "앵콜! 앵콜!", "기타 솔로! 지이잉~", "예에에~!", "관객은 나 혼자!"],
    "play:magic": ["수리수리 마수리!", "짜잔, 마술이야!", "얍! 사라져라!", "비밀은 소매 속에…", "아브라카다브라!"],
    "play:ninja": ["닌자 출동! 슉슉", "어디 있게?", "그림자처럼 살금살금…", "닌자는 소리를 안 내", "표창 슉!"],
    "play:hideseek": ["꼭꼭 숨어라~", "나 찾아봐!", "머리카락 보일라~", "숨 참는 중…", "여기 없지롱!"],
    "play:skipping": ["깡충깡충~", "신난다!", "랄라라 깡총!", "발걸음이 가벼워~", "콩콩콩~"],
    "play:rolling": ["데굴데굴~", "굴러간다~", "으아아~ 멈춰!", "도르르~", "어디까지 굴러가지?"],
    "play:tornado": ["회오리 돌기!", "위이잉~", "태풍이다!", "빙글빙글 회오리~", "어질어질…"],
    "play:balloon": ["풍선 둥실둥실", "날아갈 것 같아!", "둥실~ 둥실~", "풍선아 날 데려가~", "구름까지 갈 거야"],
    "play:juggling": ["저글링 쇼 시작!", "하나도 안 떨어뜨렸다!", "하나, 둘, 셋, 슉슉!", "집중, 집중…", "박수 쳐 줘!"],
    "play:paperplane": ["종이비행기 슝~", "멀리 날아라!", "접고 접고, 휙!", "어디까지 가나 보자", "착륙 성공!"],
    "play:kite": ["연아 높이 날아라!", "바람 좋다!", "실 꽉 잡아야지", "하늘 높이~", "연이 춤춘다!"],
    "play:gum": ["풍선껌 크게 불기!", "펑! 터졌다", "후우우~", "얼굴에 붙었어…", "쩝쩝, 달콤해"],
    "play:meditate": ["옴~", "마음 비우는 중", "스읍… 하아…", "고요하다~", "생각 정리 중…"],
    "play:singsong": ["랄랄라~", "노래 한 곡 뽑을게!", "도레미파솔~", "흥얼흥얼~", "음정은 비밀이야"],
    "play:reading": ["책 읽는 중, 쉿", "이 이야기 재밌다", "사락사락~", "다음 장이 궁금해!", "주인공이 멋있어"],
    "play:coffeebreak": ["후루룩, 잠깐 쉬는 시간", "향 좋다~", "호로록~", "따뜻하다…", "한 모금의 여유"],
    "play:cloudwatch": ["구름 모양 보는 중", "저 구름은 토끼 같아", "솜사탕 구름이다!", "구름아 어디 가?", "저건 고래 모양!"],
    "play:tumbling": ["앞구르기!", "데굴 착지!", "휘리릭!", "한 바퀴 반!", "10점 만점에 10점!"],
    "play:sneezing": ["에, 에, 에취!", "누가 내 얘기 하나?", "에취! 실례~", "코가 간질간질…", "딸꾹! 어?"],
    "play:melting": ["녹는다~", "흐물흐물…", "스르륵…", "hot|더워서 녹았어…", "다시 굳어라, 얍!"],
    "play:clapping": ["짝짝짝!", "박수 박수!", "브라보~", "짝짝, 잘했다!", "손바닥 뜨거워"],
    "play:pogostick": ["통! 통! 통!", "스카이 콩콩~", "높이높이 콩!", "멈출 수가 없어!", "콩콩콩콩!"],
    "play:jello": ["말랑말랑~", "젤리 퍼레다!", "출렁출렁~", "탱글탱글!", "몰랑몰랑 히히"],
    "play:tantrum": ["흥! 흥!", "삐졌어… 아니 안 삐졌어!", "쿵쿵! 칫!", "흥칫뿡!", "에잇, 몰라!"],
    "play:shimmydance": ["흔들흔들~", "어깨춤 들썩!", "들썩들썩~", "웨이브~", "몸이 저절로!"],
    "play:laughfit": ["푸하하!", "배꼽 빠지겠다", "크크크크!", "웃음이 안 멈춰!", "아이고 배야~"],
    "play:sneakattack": ["살금살금… 덮쳐라!", "앗싸, 잡았다!", "쉿… 지금이야!", "기습 공격!", "히히, 놀랐지?"],
    "play:marathon": ["헥헥, 마라톤 중", "결승선까지 조금만!", "숨차다… 그래도 간다!", "후욱후욱~", "완주다!"],
    "play:sidestep": ["옆으로 옆으로~", "게걸음 사사삭", "스텝 스텝!", "쓱쓱~", "옆걸음 장인"],
    "play:crush": ["두근두근…", "콩닥콩닥~", "얼굴 빨개졌어?", "fond|너 생각하면 두근거려", "꺄, 부끄러워!"],
    "play:balloonpop": ["후우우~ 빵!", "앗, 터졌다!", "점점 커진다…", "깜짝이야!", "펑! 히히"],
    "play:tinyme": ["작아져라, 얍!", "콩알만 해졌어", "다시 커져라!", "쪼그만 퍼레~", "짠, 원래대로!"],
    "play:ballerina": ["빙그르르~", "발레리나 퍼레", "사뿐사뿐~", "까치발 빙글~", "우아하게, 우아하게"],
    "play:rollover": ["데굴~ 벌러덩", "배 보여 주기!", "뒹굴뒹굴~", "편하다~", "하늘이 보여"],
    "play:rockingchair": ["흔들흔들 의자~", "삐걱삐걱~", "느긋하다~", "이대로 졸릴 것 같아", "할머니 의자 같아"],
    "play:seesawride": ["시소 타자!", "올라갔다 내려갔다~", "쿵! 히히", "반대편엔 누가 탔게?", "위로~ 아래로~"],
    "play:swing": ["그네 타기~ 슝!", "높이높이!", "바람이 시원해~", "발 구르기!", "하늘까지 닿겠다!"],
    "play:hover": ["둥둥 떠 있는 중", "공중 부양!", "발이 안 닿아~", "무중력이다!", "스르르~ 뜬다"],
    "play:quicksand": ["으앗, 빠진다!", "살려 줘~", "끄응, 빠져나왔다!", "휴, 큰일 날 뻔했다", "모래가 잡아당겨!"],
    "play:oops": ["어이쿠!", "헛디뎠다…", "아무도 못 봤지?", "괜찮아, 괜찮아!", "어머나, 히히"],
    "play:bananaslip": ["으앗, 미끄러졌다!", "바나나 껍질 누구야!", "쭈욱~ 쿵!", "엉덩이 아파…", "그래도 멋있게 넘어졌지?"],
    "play:brrr": ["으으, 추워", "덜덜덜…", "이가 딱딱딱!", "cold|진짜 춥다, 호호~", "따뜻한 데 없나?"],
    "play:explorer": ["탐험 출발!", "뭔가 발견할 것 같아", "여긴 처음 와 봐!", "탐험 일지 쓸 거야", "지도엔 없는 길이다!"],
    "play:whatever": ["흥, 그러거나 말거나~", "별로 안 궁금해~", "뭐 어때!", "에이~", "아무렴 어때"],
    "play:skygaze": ["하늘 예쁘다", "저 구름 좀 봐", "하늘이 높다~", "night|별이 반짝반짝", "rain|빗방울 떨어진다…"],
    "play:shytime": ["부끄부끄…", "쳐다보지 마~", "얼굴 숨기기!", "히잉, 부끄러워", "살짝만 봐…"],
    "play:chuckles": ["킥킥킥!", "웃긴 거 생각났어", "흐흐흐~", "참으려고 했는데… 푸핫!", "크크, 비밀이야"],
    "play:sadmovie": ["훌쩍… 슬픈 장면이야", "눈물 나…", "흑흑, 주인공아…", "휴지 어디 있지?", "그래도 해피엔딩이야!"],
    "play:pushups": ["팔굽혀펴기 하나!", "둘! 끄응…", "셋! 힘들다…", "근육아 자라라!", "열 개 성공!"],
    "play:morningstretch": ["으~ 쭉!", "기지개 쭈욱~", "뼈가 우두둑!", "morning|아침 체조 끝!", "개운하다~"],
    "play:swingarms": ["팔 휘휘~", "빙글빙글 팔 돌리기", "어깨가 시원해!", "휘익휘익~", "프로펠러다!"],
    "play:helicopter": ["위잉~ 헬리콥터!", "이륙!", "두두두두~", "구조대 출동!", "하늘 순찰 중"],
    "play:birdie": ["파닥파닥!", "나도 날 수 있어!", "짹짹~", "날개야 펴져라!", "조금 떴다! 진짜야!"],
    "play:orchestra": ["자, 연주 시작!", "브라보!", "바이올린 파트!", "빰빰빰~", "지휘자 퍼레입니다"],
    "play:drummer": ["둥둥 탁!", "드럼 솔로!", "쿵쿵 따!", "두구두구두구~", "심벌즈 챙!"],
    "play:selfhug": ["나를 꼬옥~", "토닥토닥, 잘하고 있어", "포근하다~", "셀프 허그!", "따뜻해졌어"],
    "play:superhero": ["정의의 퍼레 등장!", "출동!", "망토 휘날리며~", "도움이 필요해?", "슈퍼 파워 충전!"],
    "play:champion": ["우승이다!", "내가 챔피언!", "트로피 번쩍!", "위 아 더 챔피언~", "고마워요, 여러분!"],
    "play:highfives": ["하이파이브! 짝!", "한 번 더! 짝!", "손바닥 짝짝!", "나랑도 해 줘!", "기분 최고!"],
    "play:goodbye": ["안녕안녕~", "또 만나!", "손 흔들기~", "잘 가, 구름아!", "바이바이~"],
    "play:comehere": ["이리 와 봐~", "여기 여기!", "좋은 거 보여 줄게", "쉿, 가까이 와 봐", "손짓 손짓~"],
    "play:secret": ["쉿, 비밀이야", "아무한테도 말하면 안 돼", "속닥속닥…", "비밀 지키기 약속!", "아무도 없지?"],
    "play:puzzled": ["음… 뭐였더라?", "아하! 생각났다", "갸우뚱?", "머리를 굴려 보자…", "물음표가 둥둥"],
    "play:applause": ["짝짝짝짝!", "기립 박수!", "최고야 최고!", "앵콜~", "박수가 멈추질 않아!"],
    "play:antennadance": ["더듬이 춤!", "까딱까딱~", "더듬이가 신났어", "삐용삐용~", "전파 수신 중!"],
    "play:radar": ["레이더 가동!", "삐빅, 뭔가 감지!", "어디서 재밌는 냄새가?", "탐지 중… 탐지 중…", "찾았다!"],
    "play:noodle": ["흐느적~", "국수처럼 흐물흐물", "웨이브~", "몸이 말랑해졌어", "후루룩 국수 춤!"],
    "play:zigzagrun": ["지그재그!", "요리조리~", "못 잡지롱!", "쌩쌩~", "번개처럼!"],
    "play:dizzyorbit": ["빙글빙글 궤도 비행~", "별이 돈다…", "어질어질~", "우주 여행 중!", "멈춰 줘~"],
    "play:daydream": ["음냐… 좋은 꿈", "헤헤, 상상 중", "구름 위 소풍~", "꿈속에선 내가 왕!", "몽글몽글~"],
    "play:snacktime": ["냠냠 간식 시간!", "맛있겠다…", "츄릅~", "한 입만 더!", "바삭바삭~"],
    "play:leafcatch": ["낙엽 잡기!", "팔랑팔랑~", "잡았다!", "autumn|가을 냄새 난다", "바스락바스락"],
    "play:snowplay": ["눈이다!", "차가워, 히히", "눈송이 받기!", "뽀드득뽀드득", "winter|눈사람 만들 거야!"],
    "play:confetti": ["축하해! 빵빠레!", "짜잔!", "팡파레~", "오늘은 축제다!", "알록달록 예쁘다!"],
    "play:yoyo": ["요요 묘기!", "올라갔다 내려갔다", "슈웅~ 착!", "요요 마스터!", "엉켰다… 히히"],
    "play:frisbee": ["원반 날아간다!", "받아라!", "휘익~", "멀리멀리!", "잡았다, 나이스!"],
    "play:pinwheel": ["바람개비 빙글빙글", "후~ 돈다 돈다", "바람아 불어라~", "팽글팽글~", "알록달록 돈다!"],
    "play:kickball": ["슛! 골인?", "공아 굴러가라~", "뻥! 멀리 간다!", "드리블 실력 봐!", "너도 공 차 볼래? 톡 밀어 봐!", "통통통~"],
    "play:rolldice": ["주사위 던진다!", "데구르르~", "큰 숫자 나와라!", "이번엔 6이다!", "두근두근 숫자 뽑기!"],
    "play:puzzlecube": ["퍼즐 큐브 풀어 볼까?", "음… 여길 돌리면…", "두뇌 풀가동!", "너도 큐브 눌러서 풀어 봐!", "어렵지만 재밌어!"],
    "play:spintop": ["팽이 돌린다, 휙!", "빙글빙글 오래 돌아라~", "팽이 대회 시작!", "누가 오래 도나 보자", "쓰러지지 마라~"],
    "play:balloonbat": ["풍선 통통!", "떨어뜨리면 안 돼!", "높이높이 올라가라~", "통! 또 통!", "두 번 톡톡 하면 펑 할지도?"],
    "play:flutter": ["나비들이 놀러 왔다!", "팔랑팔랑 친구들~", "내 머리에 앉아 볼래?", "나비야 이리 와~", "spring|봄 나비 손님이다!"],
    "play:decorate": ["트리에 방울 달아야지~", "어디에 달까? 여기!", "반짝반짝 예쁘다", "하나 더 달아 볼까?", "트리야 예뻐져라~", "크리스마스 준비 완료!"],
    "play:admire": ["우와… 트리 예쁘다", "불빛이 반짝반짝", "보고만 있어도 좋아", "크리스마스 냄새 나~", "포근하다…", "산타 할아버지 오실까?"],
    "play:sleighride": ["딸랑딸랑~", "루돌프야 달려!", "하늘을 날아요~", "썰매 최고!", "메리 크리스마스~!", "꽉 잡아!"],
    "play:rubberduck": ["삑삑!", "오리야 안녕~", "꽥꽥 아니고 삑!", "노란 오리 귀여워", "목욕하고 싶다~"],
    "play:toycar": ["부릉부릉!", "출발~", "빵빵! 비켜 주세요~", "드리프트!", "자동차 경주다!"],
    "play:rocket": ["카운트다운!", "3, 2, 1, 발사!", "우주로 가자~", "슈웅~", "달까지 갈 수 있을까?"],
    "play:drumroll": ["둥둥둥!", "쿵짝쿵짝~", "리듬 타자!", "드럼 솔로다!", "두구두구두구…"],
    "play:musicbox": ["띠링띠링~", "오르골 소리 좋다…", "스르르 잠이 올 것 같아", "작은 음악회~", "이 노래 좋아"],
    "play:beachball": ["통통 튄다!", "비치볼이다~", "여름 생각난다!", "높이 높이!", "받아라~"],
    "play:marbles": ["데구르르~", "구슬이 반짝!", "어디까지 굴러가지?", "구슬치기 할래?", "또르르~"],
    "play:blocks": ["블록 쌓기!", "가, 나, 다!", "조심조심…", "높이 쌓아야지", "와르르 안 돼~"],
    "play:jegichagi": ["제기차기 시작!", "하나, 둘, 셋…", "떨어뜨리면 안 돼!", "톡! 톡! 톡!", "너도 제기 톡 쳐 봐!", "몇 개까지 찰 수 있을까?"],
    "play:badminton": ["셔틀콕 받아라~", "통! 통!", "스매시!", "높이 띄워야지", "너도 셔틀콕 톡 쳐 줘!", "랠리 길게 가 보자!"],
    "play:yutnori": ["윷이야~!", "모 나와라 모!", "윷가락 던진다!", "도, 개, 걸, 윷, 모!", "빽도만 아니면 돼~", "윷놀이 한 판!"],
    "play:ddakjichigi": ["딱지치기다!", "얍! 넘어가라!", "힘껏 내리친다!", "딱지 넘기기 고수!", "딱! 소리 좋다"],
    "play:bowling": ["볼링 한 판!", "스트라이크 가자!", "데구르르~", "핀아 쓰러져라!", "너도 공 톡 굴려 봐!"],
    "play:basketball": ["슛!", "농구 골대다!", "들어가라~", "3점 슛 도전!", "너도 공 던져서 넣어 봐!", "덩크는 키가 모자라~"],
    "play:windup": ["드르륵 태엽 감기!", "로봇아 걸어라~", "뚜벅뚜벅~", "삐빅, 출발!", "어디까지 가나 보자"],
    "play:jackinthebox": ["깜짝 상자다…", "딩동댕~ 언제 나올까?", "두근두근…", "깜짝 놀랄 준비!", "또 돌려 볼까?"],
    "play:gacha": ["뽑기 한 판!", "뭐가 나올까?", "드르륵~", "처음 보는 거 나와라!", "캡슐 열어 보자!"],
    "play:xylophone": ["반짝반짝 작은 별~", "실로폰 연주회!", "도레미파솔라~", "통통 맑은 소리", "너도 실로폰 쳐 볼래?"],
    "play:dominoes": ["도미노 세우는 중…", "조심조심~", "톡 밀면…", "와르르 간다!", "도미노 성공할까?"],
    "play:bubblepop": ["뽁뽁이다!", "뽁! 뽁!", "이거 터뜨리면 개운해", "하나도 안 남기고!", "너도 뽁뽁이 터뜨려 볼래?"],
    "play:tictactoe": ["틱택토 한 판!", "어디에 둘까…", "○ 차례!", "한 줄 만들어야지", "나랑 틱택토 할래?"],
    "play:memorygame": ["짝 맞추기다!", "어디였더라…", "기억력 테스트!", "같은 그림 찾기~", "나랑 짝 맞추기 할래?"],
    "play:painting": ["그림 그리는 중~", "쓱쓱 싹싹", "무슨 색 쓸까?", "화가 퍼레!", "너도 그림판에 그려 볼래?"],
    "play:fortune": ["동서남북!", "오늘 운세 볼까?", "어디 볼까~", "접었다 폈다~", "좋은 말 나와라!"],
    "play:trampoline": ["방방이다!", "높이높이~", "통! 통! 통!", "구름까지 닿겠다!", "공중에서 한 바퀴?"],
    "play:gardening": ["물 주기 시간~", "쑥쑥 자라라!", "꽃 피면 보여 줄게", "촉촉~", "새싹아 안녕"],
    "play:stargaze": ["별 관측 중…", "저기 반짝이는 별!", "북두칠성 찾았다!", "우주는 넓다…", "별이 쏟아질 것 같아"],
    "play:ukulele": ["띵가띵가~", "우쿨렐레 연주!", "알로하~", "한 곡 뽑아 볼까?", "여름 노래다!"],
    "play:recorder": ["삐리리~", "리코더 연주!", "도레미~", "삑사리 났다, 히히", "학교 종이 땡땡땡~"],
    "play:bugcatch": ["잠자리 잡자!", "살금살금…", "잠자리채 준비!", "얍!", "잡았다 놓아주기!"],
    "play:fishing": ["낚시 시간~", "기다림이 중요해…", "찌가 움직인다!", "월척 나와라!", "물고기야 와 줘~"],
    "toy:fortune": ["오늘은 웃을 일이 생긴대!", "행운의 색은 노랑이래~", "행운의 숫자는 7이래!", "뜻밖의 칭찬을 듣게 된대~", "고양이를 보면 행운이래!",
      "맛있는 걸 먹게 된대!", "좋아하는 노래가 들린대~", "오늘은 하늘을 보면 좋대", "반가운 연락이 온대!", "작은 행운이 두 번 온대!",
      "rain|빗소리가 행운을 데려온대~", "winter|따뜻한 일이 생긴대!", "행운의 물건은 우산이래", "오늘은 뭐든 잘 풀린대!"],
    // a toy the user flung away (board.js toys: flung): 퍼레 sees it go, brings it back, or finds it too far to reach
    "toy:thrown": ["앗, 날아간다!", "우와, 엄청 멀리 갔다!", "어어, 어디까지 가?", "내가 가져올게!", "잠깐만, 가지러 갈게~", "슝~ 멀리도 던졌다!", "헉, 장난감아!"],
    "toy:fetched": ["가져왔다!", "찾았다~ 여기 있어!", "주워 왔어, 또 던져 볼래?", "헤헤, 다시 놀자!", "무사히 구출!", "짠, 돌아왔다~"],
    "toy:far": ["너무 멀리 갔다~", "저기까지는 못 가겠어…", "으앗, 거긴 너무 멀어!", "가져와 줄래? 히히", "저기서 쉬고 싶은가 봐"],
    // called with a tap on the floor (board.js b._call, the pad's pal): it comes, comes halfway, would rather stay (or is too
    // sleepy), is in the middle of a play, or gives in to being called again and again
    "call:come": ["왔어!", "짠, 여기!", "부르셨어요? 히히", "나 왔다~", "여기 맞지?", "달려왔어!", "응, 왜 불렀어?", "불러서 왔지~"],
    "call:half": ["여기까지만~", "더 가야 해?", "반만 갈게, 히히", "여기서도 잘 보여!", "나머지는 이따가~", "한 번 더 불러 봐~"],
    "call:no": ["싫어~ 히히", "지금은 여기가 좋아", "안 가~ 메롱", "음… 조금 이따가!", "여기가 딱 좋은데?", "잡아 봐라~", "못 들은 척~"],
    "call:sleepy": ["졸려… 조금만 이따가", "하암, 못 가겠어…", "눈이 감겨…", "꾸벅… 여기 있을래"],
    "call:busy": ["잠깐만, 이것만 하고!", "지금 노는 중이야~", "이것만 끝내고 갈게!", "조금만 기다려 줘~"],
    "call:again": ["알았어, 알았어~ 갈게!", "에이, 못 이기겠다~", "자꾸 부르니까 간다!", "갈게 갈게~"],
    "call:far": ["거긴 자리가 없어~ 여기까지!", "여기서 볼게, 히히", "더는 못 가~", "여기까지가 딱이야", "거긴 좁아서 못 서~", "최대한 가까이 왔어!"],
    // called from under its zone at the top of the page (준: "퍼레 윗구역에만 있게 해줘 아래로 안 내려오게"): it leans down, and stays up
    "call:low": ["난 위에서 볼게, 히히", "아래는 안 내려갈래~", "여기까지만! 위가 좋아", "내 자리는 위쪽이야~", "위에서 내려다볼게!", "거긴 앱들 자리잖아~", "아래엔 안 가~ 여기서 봐!"],
    "call:back": ["이제 내 자리로~", "또 불러 줘!", "총총, 돌아간다~", "잘 놀았다, 히히"],
    "play:meteors": ["별똥별이다!", "소원 빌 시간이야!", "하나, 둘, 셋… 우와!", "밤하늘 쇼 시작!", "슝~ 슝~ 별이 떨어진다"],
    "play:fireflies": ["반딧불이다!", "반짝반짝 예쁘다", "작은 별 같아", "night|밤에만 오는 친구야", "하나, 둘, 셋…"],
    "play:dice": ["주사위 굴려 볼까?", "무슨 숫자 나올까?", "데구르르~", "6 나와라!", "또 굴린다, 얍!"],

    // ── a feeling on its face while it plays: short sounds and words ──
    "feel:joy": ["신난다!", "야호!", "헤헤~", "룰루랄라~", "기분 최고!", "좋아좋아!", "우하하!", "히힛!", "얏호~", "랄랄라!", "night|헤헤, 조용히 신나는 중"],
    "feel:laugh": ["꺄르르!", "푸하하!", "크크크~", "히히히!", "깔깔깔!", "킥킥!", "흐흐~", "헤헤헷!"],
    "feel:surprise": ["앗!", "헉!", "오잉?", "깜짝이야!", "엥?", "어머나!", "우와!", "에엑?", "히익!", "어라라?"],
    "feel:proud": ["어때, 멋지지?", "에헴!", "역시 나야!", "후훗~", "짜잔!", "해냈다!", "브이!", "식은 죽 먹기!"],
    "feel:calm": ["후~", "평화롭다~", "음~ 좋다", "포근해~", "스르르~", "느긋느긋~", "휴우~", "마음이 말랑해"],
    "feel:dizzy": ["어질어질~", "빙글빙글…", "별이 보여…", "으으, 핑 돈다", "헤롱헤롱~", "세상이 돌아~"],
    "feel:sleepy": ["하아암…", "졸려…", "꾸벅꾸벅…", "음냐…", "눈꺼풀이 무거워", "쿨…"],
    "feel:shy": ["부끄…", "히잉~", "에헤헤…", "보지 마~", "얼굴 빨개졌어"],
    "feel:curious": ["음?", "뭐지 뭐지?", "킁킁…", "궁금해!", "어디 보자~", "아하!", "오호라~"],
    "feel:sad": ["흐잉…", "칫…", "흥!", "시무룩…", "에잇…", "훌쩍…"],
    "feel:cold": ["으슬으슬~", "덜덜덜…", "추워추워!", "호호~"],
    "feel:hot": ["헥헥…", "덥다 더워~", "땀 삐질…", "부채질 부채질~"],
    "feel:love": ["두근두근~", "콩닥콩닥!", "몽글몽글~", "좋아해~", "하트 뿅뿅!"],
    "feel:sneaky": ["살금살금…", "쉿!", "흐흐흐…", "몰래몰래~", "아무도 모르게~"],
    "feel:food": ["츄릅~", "냠냠!", "맛있다~", "배고파…", "꿀꺽!"],
    "feel:ouch": ["아야!", "아얏!", "으앗!", "아이고~", "쿵!"],
    "feel:fume": ["흥!", "칫칫!", "부글부글~", "에잇!"],
    "feel:sing": ["랄라~", "♪ 흥얼흥얼", "룰루~", "도레미~", "라라라~"],

    // ── the first words of 퍼레와 대화 (준: "퍼레의 페르소나랑 거리가 먼 첫 메세지가 떠있어", "퍼레의 말투로") ──
    chathi: ["뭐든 물어봐! 가볍게 알려 줄게", "나 불렀어? 궁금한 거 말해 줘!", "오늘은 무슨 얘기 할까?", "심심했는데 잘 왔어! 뭐 물어볼래?", "궁금한 거 있으면 톡 던져 줘!",
      "나랑 수다 떨자! 뭐든 좋아", "헤헤, 대화방 입장! 뭐부터 할까?", "morning|좋은 아침! 뭐든 물어봐~", "night|밤이네, 조용조용 얘기하자", "dawn|이 시간에 왔어? 나 깨어 있어!",
      "lunch|점심은 먹었어? 궁금한 것도 물어봐!", "evening|오늘 하루 어땠어? 얘기해 줘"],

    // ── waking at dawn when the screen comes on (준: "자다가 휴대폰 켜면 잠시 뒤 일어나게") ──
    wake: ["음냐… 왔어?", "하아암~ 깼다!", "으음… 벌써 아침이야?", "dawn|쉿, 아직 새벽이야…", "눈 비비는 중…", "잘 잤다~", "음냐음냐… 아, 안녕!",
      "꿈에서 너 봤어", "부스스… 나 깼어!", "dawn|이 시간에 깼구나, 나도 깼어", "morning|좋은 아침! 하아암~", "졸려… 그래도 반가워", "기지개 쭈욱~ 이제 일어났어", "에취… 아니 하아암~"],

    // ── a choice picked under its question, when no AI answers ──
    answer: ["헤헤, 그렇구나!", "알려 줘서 고마워!", "오, 그랬구나!", "역시 그럴 줄 알았어", "히히, 좋은 대답이야", "그 대답 마음에 들어!", "오호~ 그렇단 말이지", "응응, 알겠어!",
      "우와, 신기하다!", "다음에 또 물어볼게!", "흐흥, 메모 메모~", "그럼 나도 그렇게 생각할래"],

    // ── a sound now and then while it plays, any play ──
    solo: ["need-bored|심심해서 데굴데굴 굴러다니는 중", "need-bored|뭐 재밌는 거 없나~", "need-playful|놀자 놀자!", "need-playful|몸이 근질근질해!",
      "need-sleepy|눈꺼풀이 무거워…", "need-sleepy|조금만 졸아도 될까…", "need-curious|저건 뭘까? 궁금하다", "need-curious|오늘은 어디를 탐험해 볼까",
      "need-fond|{t} 보고 싶었어!", "need-fond|{t} 오나 기다리는 중", "you-cat,#pet|고양이 털 날리는 계절이야", "you-dog,#pet|산책 냄새가 나는 것 같아",
      "you-coffee,#drink|어디서 커피 향 나는 것 같아", "you-workout,#body|나도 같이 스트레칭할래, 쭉~", "you-music,#music|흥얼흥얼, 노래 한 곡 듣고 싶다", "you-cook,#food|맛있는 냄새 상상 중…",
      "얍!", "으쌰!", "호잇!", "룰루~", "헤헤", "히힛", "오예!", "뿅!", "쨘!", "둠칫!", "후훗", "랄라~", "얏호!", "에헤헤", "좋아!", "신난다~",
      "night|살금살금…", "night|쉿, 조용히 놀기", "rain|토독토독~", "music|둠칫둠칫!", "cold|으슬으슬~", "hot|헥헥…", "snow|눈이다~", "morning|으라차차!", "fond|헤헤헷"],
    // ── when a play ends ──
    done: ["재밌었다!", "후~ 신났다", "한 판 더 할까?", "휴, 땀 났다", "다음엔 뭐 하지?", "오늘도 잘 놀았다", "히히, 만족!", "또 해야지~", "짱 재밌어!", "night|이제 살살 놀아야지"],


    // ── roaming between plays ──
    roam: ["여기 좋다!", "어디 가 볼까?", "순찰 중~", "탐험 중이야", "이쪽엔 뭐가 있을까?", "산책 산책~", "발 도장 쾅!", "새로운 자리 발견!",
      "총총총~", "뚜벅뚜벅", "랄랄라~ 산책", "톡톡톡~", "어디 보자~", "이 자리 마음에 들어", "영차영차", "쫄래쫄래~", "뽈뽈뽈~", "두리번두리번",
      "night|살금살금 순찰…", "rain|비 피해서 이쪽으로!", "music|리듬 타며 걷기~", "cold|종종걸음 종종~", "hot|그늘 찾는 중…"]
  };

  // ── now, as tags ──
  function tags(env, info) {
    const d = new Date(), h = d.getHours(), day = d.getDay(), month = d.getMonth() + 1, date = d.getDate(), e = env || {}, w = (info && info.weather) || {};
    const t = new Set([h < 5 ? "dawn" : h < 11 ? "morning" : h < 14 ? "lunch" : h < 18 ? "afternoon" : h < 22 ? "evening" : "night"]);
    if (h >= 22 || h < 2) t.add("night");
    t.add(day === 0 || day === 6 ? "weekend" : "weekday"); if (day === 1) t.add("mon"); if (day === 5) t.add("fri");
    t.add(month >= 3 && month <= 5 ? "spring" : month >= 6 && month <= 8 ? "summer" : month >= 9 && month <= 11 ? "autumn" : "winter");
    if (month === 12 && (date === 24 || date === 25)) t.add("xmas");
    if (month === 1 && date <= 2) t.add("newyear");
    if (month === 12 && date >= 29) t.add("yearend");
    if (month === 10 && date === 31) t.add("halloween");
    if (month === 11 && date === 11) t.add("pepero");
    if (month === 2 && date === 14) t.add("valentine");
    if (month === 3 && date === 14) t.add("whiteday");
    if (month === 5 && date === 5) t.add("childrenday");
    ["rain", "snow", "cold", "hot", "charging", "music", "dnd", "save", "offline", "airplane", "hungry"].forEach(k => { if (e[k]) t.add(k); });
    if (w.code != null && !e.rain && !e.snow) t.add(w.code <= 1 ? "clear" : w.code <= 3 || w.code === 45 || w.code === 48 ? "cloudy" : "");
    if (e.heart != null) { if (e.heart >= 80) t.add("fond"); else if (e.heart < 35) t.add("bored"); }
    // 생명 두뇌 (life.js): a need that is strong now ("need-bored", "need-sleepy" …); 상황판: what the user's memories say of
    // them, as tags only ("you-cat", "you-coffee": BuddyBlackboard.forBoard, never their words).
    if (typeof LIFE !== "undefined") { const n = LIFE.needs(); for (const k in n) if (n[k] >= .7) t.add("need-" + k); }
    ((info && info.board && info.board.you) || []).forEach(x => t.add("you-" + x));
    t.delete("");
    return t;
  }
  // ── topics rest (Valve's way: a line tagged "#food" waits two hours after another "#food" line) ──
  let topics = {};
  try { topics = JSON.parse(localStorage.getItem("gyeotTopics") || "{}") || {}; } catch (e) { topics = {}; }
  const TOPIC_REST = 2 * 3600000;
  function rested(tag) { return !tag.startsWith("#") || Date.now() - (topics[tag] || 0) > TOPIC_REST; }
  function said(line) {
    let changed = false; line.tags.forEach(t => { if (t.startsWith("#")) { topics[t] = Date.now(); changed = true; } });
    if (changed) try { localStorage.setItem("gyeotTopics", JSON.stringify(topics)); } catch (e) {}
  }

  // ── lines said lately (this screen), so the same one waits its turn ──
  let recent = [];
  try { recent = JSON.parse(localStorage.getItem("gyeotTalk") || "[]"); } catch (e) { recent = []; }
  function keep(text) {
    recent = recent.filter(x => x !== text).concat([text]).slice(-80);
    try { localStorage.setItem("gyeotTalk", JSON.stringify(recent)); } catch (e) {}
  }
  function parse(line) { const i = line.indexOf("|"); return i < 0 ? {tags: [], text: line} : {tags: line.slice(0, i).split(","), text: line.slice(i + 1)}; }

  /**
    A line for this moment, or "" when the pool has none that fits: of the lines whose tags all hold now, those not said
    lately; the more tags a line matches the likelier it is (each tag counts four times a plain line), by chance among them.
  */
  function pick(moment, env, info, fitting) {
    const now = tags(env, info), pool = P[moment] || [], title = (info && info.title) || "대장님";
    // fitting: only a line made for this moment (tagged, every tag holding now), not everyday chatter.
    // A topic tag ("#food") holds while its topic has rested; it does not count toward fitting more of now.
    const fit = pool.map(parse).filter(l => l.tags.every(t => t.startsWith("#") ? rested(t) : now.has(t)) && (!fitting || l.tags.some(t => !t.startsWith("#"))));
    if (!fit.length) return "";
    let fresh = fit.filter(l => !recent.includes(l.text)); if (!fresh.length) fresh = fit;
    let total = 0; const weights = fresh.map(l => { const w = 1 + 4 * l.tags.filter(t => !t.startsWith("#")).length; total += w; return w; });
    let r = Math.random() * total, chosen = fresh[0];
    for (let i = 0; i < fresh.length; i++) { r -= weights[i]; if (r <= 0) { chosen = fresh[i]; break; } }
    keep(chosen.text); said(chosen);
    return chosen.text.replaceAll("{t}", title);
  }

  /**
    Whose words for this moment: "preset" (these, at once), "ai" (the AI writes it) or "both" (a short sound from here, then
    the AI). ai: whether an AI is there and has not spoken in the last twelve seconds.
  */
  // A tap is the AI's (준: "터치할때 프리셋 문구를 너무 많이 뱉어"); quick reactions and the phone's moments mostly these.
  const AI_SHARE = {tap: 1, back: 0.6, hi: 0.35, app: 0.6, poke: 0.1, pet: 0.2, shake: 0.2, charge: 0.25, hungry: 0.3, heat: 0.3, save: 0.2, music: 0.3};
  function mix(moment, ai) {
    if (!ai) return "preset";
    const share = AI_SHARE[moment] == null ? 0 : AI_SHARE[moment];
    return Math.random() < share ? "ai" : "preset";
  }
  function size() { let n = 0; for (const k in P) n += P[k].length; return n; }
  /*
    What 퍼레 never says by itself (퍼레 두뇌 2.0 3단계 프리셋 정리; BuddyMind's CHORES, MONEY and NAG): money and prices, chores,
    cheering or telling the user to rest unasked (a play of cheering is a play), asking what 퍼레 cannot know (what they ate,
    did, found), and "기억해 둘게" from a line that remembers nothing. talk.test.js holds every pool to it, and the lines the
    line factory makes (board.js) pass it before they are said.
  */
  const NEVER = [
    ["money", /코인|주식|시세|월급|용돈|투자|가격|(?:^|\s)돈(?:\s|이|을|은|$)/],
    ["chores", /청소해|삭제해|백업|용량|저장\s*공간|업데이트|파일/],
    ["nag", /힘\s*내|화이팅|파이팅|쉬어|푹\s*쉬|무리\s*하지/],
    ["unknowable", /(?:뭐\s*먹었|뭐\s*했어|어디\s*갔었|뭐\s*찾았|오늘\s*어땠)[^?]*\?/],
    ["fakeMemory", /기억해\s*둘게|기억할게|기억해\s*놓을게|잊지\s*않을게/],
  ];
  /** Why a line may not be said by itself in this pool ("" when it may). */
  function never(text, pool) {
    const t = String(text || "");
    for (const [why, re] of NEVER) if (re.test(t) && !(why === "nag" && String(pool || "").startsWith("play:"))) return why;
    return "";
  }
  /**
    A line 대사 공장 made (BuddyLines: "pool|tags|text"), added to its pool when it keeps the rules here too and is not there
    yet; false otherwise. Only 퍼레's own moments take them.
  */
  const MADE_FOR = ["solo", "tap", "back", "roam", "done"];
  function add(made) {
    const parts = String(made || "").split("|"); if (parts.length !== 3) return false;
    const [pool, tags, text] = parts.map(x => x.trim());
    if (!MADE_FOR.includes(pool) || !text || text.length > 40 || never(text, pool)) return false;
    // Coming back, 퍼레 says its own thing; it does not quiz the user (the same rule launcher.test.js holds the built-in pools to).
    if (pool === "back" && /\?\s*[~!]*$/.test(text)) return false;
    const line = (tags ? tags + "|" : "") + text;
    P[pool] = P[pool] || []; if (P[pool].some(l => parse(l).text === text)) return false;
    P[pool].push(line); return true;
  }
  return {pick, mix, tags, size, never, add, pools: () => Object.keys(P), lines: k => (P[k] || []).map(l => parse(l).text)};
})();
