# OMNI AI — Fixed v3 (Final)

একটি ZIP-এ দুটি ভার্সন: **Android অ্যাপ** (`app/`) আর **PC ভার্সন** (`pc/`)।
Extract করে যেকোনো একটা চালালেই হবে।

## কী কী ফিক্স হয়েছে এই v3-তে

### 🎙️ কথা শোনা ও রেসপন্স (Real-time)
- **Android:** কথা বলার মাঝখানের (partial) লেখা লাইভ দেখা যায়; silence ধরা 950ms → 650ms — বলা শেষ হলেই সাথে সাথে কাজ শুরু।
- **PC:** interim লেখা শব্দে শব্দে দেখা যায়; final result 250ms-এ কমিট (আগে 500ms), interim-only 700ms বিরতি (আগে 1200ms)।
- দুই প্ল্যাটফর্মেই কমান্ড পেলেই তাৎক্ষণিক ack: স্ক্রিনে "শুনেছি — কাজ শুরু করছি…" + PC-তে "হ্যাঁ Mubarak Sir, এখনই করছি।" ভয়েস, প্রথম কাজ চলার সময়ই।
- **টেক্সট আর ভয়েস একসাথে:** Android Live-এ ট্রান্সক্রিপ্ট কথা চলার সময়ই স্ক্রিনে আসে (আগে কথা শেষ হওয়ার পর আসত)। REST fallback-এও এখন উত্তর শোনা যাবে, শুধু টেক্সট নয়। PC-তে টেক্সট সাথে সাথে, ভয়েস তার ঠিক পেছনে — দুটোই real-time।

### 🛑 START AI / STOP AI
- **Android:** STOP চাপলেই UI সাথে সাথে OFF (সার্ভিসের উত্তরের অপেক্ষা নেই), মাইক/recognizer সাথে সাথে বন্ধ, সার্ভিস সরাসরি stop।
- **PC:** STOP AI চাপলে অর্ধেক-শোনা কথা আর কমান্ড হিসেবে পাঠানো হয় না (আগের বাগ), ভয়েস + চলমান কাজ দুটোই সাথে সাথে বন্ধ।

### 🤖 Agent / Assistant মোড ও "পারবো না"
- **NEVER-REFUSE নিয়ম (দুই প্ল্যাটফর্ম, সব মোড):** "পারবো না / পারছি না / সম্ভব না / I can't" বলা সম্পূর্ণ নিষেধ। কমান্ড পেলেই প্রথম আউটপুট হবে আসল কাজ (টুল অ্যাকশন)।
  - উদাহরণ: "WhatsApp খোলো" → খোলে → "এই নাম্বারটা খোলো" → স্ক্রিন দেখে ট্যাপ করে → "এটা লিখে মেসেজ করো" → টাইপ করে। মাঝপথে থামবে না।
  - কোনো এলিমেন্ট বুঝতে না পারলে: আগে নিজে try করবে (স্ক্রল/ব্যাক করে অন্যভাবে চেষ্টা), তারপর শুধু তখনই বলবে "বুঝতে পারছি না — কোনটা বলছেন?"। **Refusal নয়, চেষ্টা আগে।**
  - একমাত্র বিরতি: বিপজ্জনক কাজে (ডিলিট/পাঠানো) Guardian অনুমতি — ALLOW দিলেই সাথে সাথে চলবে।
- **মোড আলাদা করা হয়েছে:** ASSISTANT = কথা বলা + দ্রুত one-step কন্ট্রোল, সরাসরি উত্তর। AGENT = multi-step কাজ নিজে নিজে ধাপে ধাপে সম্পূর্ণ করা।

### 🙂 Female / Male অ্যাভাটার (Lip-sync, Blink, চুল)
- মুখ/চোখ/ঠোঁটের অবস্থান দুই ছবির আসল মাপ অনুযায়ী ঠিক করা হয়েছে (আগে rig ভুল জায়গায় ছিল, তাই কিছুই দেখা যেত না)।
- **Lip-sync:** মুখ আসল ভয়েসের energy অনুযায়ী নড়ে (Android: live PCM RMS; PC: playback analyser) — কথা বললেই ঠোঁট/চোয়াল নড়ে, চুপ থাকলে একদম স্থির।
- **Eye blink:** স্বাভাবিক ব্যবধানে (2.2–4.6 সেকেন্ড, মাঝে মাঝে double-blink), চোখ বন্ধের ছায়া + lash line স্পষ্ট।
- **চুল ও মাথা:** চুলে হালকা বাতাসের দোল + মাথার খুব সূক্ষ্ম sway/breathing — Female আর Male দুটোতেই natural লাগে।
- PC-তে অ্যাভাটার পছন্দ এখন মনে থাকে (reload-এও একই থাকবে)।

### 🎙️ কাজের মাঝখানে কথা বলা (Mid-task steering) + 📐 Blueprint (নকশা)
- কাজ চলাকালীন বললেই শুনবে (mic বন্ধ হবে না):
  - **"থামো"** বললে সাথে সাথে থেমে যাবে।
  - **নতুন কাজ** বললে ("এটা ছেড়ে এটা করো" বা যেকোনো নতুন command) আগেরটা ছেড়ে নতুনটাতে চলে যাবে।
  - **"এটাও করো" / "করতে থাকো, এটাও করো"** বললে আগেরটা শেষ করেই পরেরটা করবে (কিউতে যোগ হবে)।
  - মাঝপথে **প্রশ্ন/উত্তর** বললে loop-এর পরের ধাপেই সেটা ব্যবহার করবে।
- **Mini window / Floating-এ live কাজ দেখা:** SHARE SCREEN-এর মিনি উইন্ডোতে (PC-র টুকরো Tk window ও Android floating HUD দুটোতেই) এখন দেখা যায় OMNI এখন কোথায় কী করছে — step, action, active window/app, আর কিউতে কয়টা কাজ বাকি।
- **Agent Mode blueprint (নকশা):** কাজ পেলেই প্রথমে মূল এজেন্ট (NEXUS-PLANNER) নকশা বানিয়ে ধাপগুলো সহকারী এজেন্টদের মধ্যে ভাগ করে দেয় — SPECTRA-VISION স্ক্রিন দেখে জায়গা চিনবে, EXECUTOR-BOT কাজ করবে, GUARDIAN-CORE নিরাপত্তা দেখবে। HUD-এর 4-AGENT SQUAD কার্ডের নিচে নকশার ধাপগুলো live আপডেট হয়; কার্ডে tap করলে বড় blueprint view খোলে। সব শেষ হলে জমা দেওয়ার উত্তর বলবে।

- **Multi-Agent System — Phase 2 (Planner + Task Divider):** Agent Mode-এ এখন Planner Agent ছোট text call দিয়ে আসল plan বানায় (fail হলে আগের template fallback — প্রথম action দেরি হয় না), Task Divider কাজ ছোট ছোট ধাপে ভাগ করে Browser/File/Code/App/Voice Worker ঠিক করে, আর প্রতিটা ধাপের অবস্থা Pending/Running/Done/Failed লাইভ দেখা যায় (ভুল হলে লাল)। Assistant Mode-এ planner call হয় না — আগের মতোই দ্রুত।
- **Multi-Agent System — Phase 3 (Worker Agents):** File Worker এখন সরাসরি `FILE_READ` (file পড়া — content সাথে সাথে result-এ আসে), `FILE_LIST` (folder তালিকা) আর `FILE_WRITE` (file লেখা — Guardian approval ছাড়া হয় না) ব্যবহার করে; কোডের কাজ হলে একই লেখা Code Worker-এর নামে যায়। প্রতিটা Worker শেষে report দেয় (কী করলো + result) — নকশার ধাপে লাইভ দেখা যায়; Omni কথা বললে Voice Worker-এর activity-ও দেখা যায়।
- **Multi-Agent System — Phase 4 (Checker Agent + Memory):** প্রতিটা Worker step-এর পর Checker Screen ও Result দেখে যাচাই করে; ভুল হলে hint দিয়ে আবার চেষ্টা করায় (সর্বোচ্চ ৩ বার), তারপর Sir-কে জিজ্ঞাসা করে — মিথ্যা "হয়ে গেছে" বলা হয় না। Task Memory (`pc/omni_task_memory.json`) শেষ কাজ, ভুল আর ঠিক করাটা মনে রাখে; পরের একই রকম কাজে আগের lesson Omni-র সামনে তুলে ধরা হয় যাতে একই ভুল পুনরায় না হয়।
- **Multi-Agent System — Phase 5 (Architecture UI + Cinema + SFX):** squad কার্ডে tap করলে পুরনো কালো-নীল circuit style-এই ৯ Agent-এর Architecture নকশা খোলে — মাঝখানে Meeting জায়গা, তার দিয়ে জোড়া node, কাজ এগোলে আলো এক Agent থেকে আরেকজনের কাছে দৌড়ায়, সাহায্য/জিজ্ঞাসায় সবাই Meeting-এ জড়ো হয় আর Speech Bubble-এ কথা দেখা যায়। App খুললে cinema zoom intro; Settings-এ Cinema Animation বন্ধ আর SFX volume করা যায় (দুর্বল PC-র জন্য)। প্রতিটা কাজের আলাদা synthesized sci-fi sound (WebAudio, কোনো audio file নয়) — Omni কথা বলার সময় SFX আস্তে হয়ে যায়।
- **Multi-Agent System — Phase 6 (Mode Separation):** Assistant Mode আর Agent Mode এখন পুরা আলাদা ঘর। Assistant-এ শুধু Omni একা (orb/avatar, mic, chat — কোনো squad card, architecture, meeting বা bubble দেখা যায় না); Agent-এ orb-এর জায়গায় হোম স্ক্রিনেই ৯ Agent-এর architecture লাইভ, squad/blueprint card দৃশ্যমান। Mode বদলালে চলমান কাজ থামে না — Task Memory থেকে একই কাজ চলতে থাকে, শুধু পর্দা বদলায়।
- **Multi-Agent System — Phase 7 (Startup Briefing + Latest News):** App চালু হলেই Omni নিজে থেকে কথা বলবে — Task Memory থেকে আগের অসমাপ্ত কাজটা মনে করিয়ে দেবে, তারপর পাবলিক RSS (বিবিসি বাংলা / প্রথম আলো / আল জাজিরা, কোনো API key ছাড়া) থেকে শীর্ষ ৫টি খবরের শিরোনাম source-সহ পড়ে শোনাবে আর হোম স্ক্রিনের 📰 OMNI BRIEFING panel-এও দেখাবে। আগের বার দেখানো খবর আবার দেখাবে না (seen-store dedupe)। Browser-এর sound unlock-এর আগে লেখা দেখা যাবে, কণ্ঠ শুরু হবে unlock-এর পর। Settings-এ Startup Speech আর Latest News আলাদা করে বন্ধ করা যায়।
- **Multi-Agent System — Phase 8 (Brain-first + Unique Speech + Voice-Gender Lock + Research):** Omni এখন অন্ধের মতো শোনে না — context আর শেখা নাম/জায়গা (Task Memory entities) দেখে অর্থ বুঝে কাজ করে; দুই অর্থ সম্ভব হলে আন্দাজ না করে Sir-কে জিজ্ঞাসা করে, আর correction মনে রাখে। সর্বশেষ/দাম/খবরের মতো current fact-এ live web research করে source-সহ বলে, old/new আলাদা করে, না পেলে সৎভাবে "পাইনি" বলে — কখনো বানায় না। একই spoken line বারবার বলে না (সাম্প্রতিক লাইন মনে রেখে fresh করে বলে)। Avatar+Soul+Voice gender lock: Female⇒female voice, Male⇒male voice, Orb⇒designated voice — একটা বদলালে তিনটাই একসাথে বদলায়, server প্রতি speech-এর আগে যাচাই করে ভুল gender ঠিক করে দেয়, আর সব .env-এ persist থাকে।
- **Follow-up fixes (user device feedback):** খবর এখন Gemini দিয়ে বাংলায় লিখে বলা হয় (screen-এও বাংলা শিরোনাম; Gemini না পেলে আগের fallback) · কথার গতি brisk/moderately-fast style + ছোট reply (12-18 শব্দ) + লম্বা ফলের spoken cap (chat-এ পুরোটা, মুখে শুরুটা) · STRUCTURE & CONSISTENCY + LANGUAGE rules — সোজা গোছানো উত্তর, আগের কথার সাথে মিল রেখে, বাংলায় বললে বাংলা script-এ · Orb-এ ফেরার bug fix — Orb voice মনে রেখে restore হয়, persona guard-এ voice event আর Orb থেকে টেনে নেয় না · নকশা (blueprint) এখন কার্ড-আকারে — প্রতি ধাপ এক card, বাঁকা তারের মতো wire দিয়ে জোড়া (সবুজ=হয়ে গেছে, হলুদ pulse=চলছে, লাল=ভুল)।
- **Returning-visit memory + Jarvis clock (user follow-up):** Omni মনে রাখে শেষবার কখন এসেছিলেন/বের হয়েছিলেন (Task Memory `last_seen`, server-এ persist) — কিছুক্ষণ, কয়েক দিন, মাস এমনকি বছর পর ফিরলেও startup-এ বাংলায় বলবে "শেষবার আপনি এসেছিলেন [তারিখ ও সময়] — ৩ দিন/১ মাস/১ বছর আগে। আবার স্বাগতম Sir।", তারপর আগের অসমাপ্ত কাজের স্মরণ, তারপর খবর। HUD-এর উপরে Jarvis-স্টাইল live ঘড়ি (বাংলা দিনের ভাগ + সময় + তারিখ, প্রতি সেকেন্ডে update) আর startup-এর সালাম সময় অনুযায়ী (শুভ সকাল/দুপুর/সন্ধ্যা/রাত্রি)। খবরে spoken অংশ এখন সংক্ষিপ্ত সারাংশ (৩-৪ বাক্য, গুরুত্বপূর্ণ ২-৩টা খবর source-সহ), বাকি শিরোনামগুলো screen-এর OMNI BRIEFING headline list-এ।
- **দ্রুত মানবসুলভ কথা + blueprint সার্কিট ডায়াগ্রাম (user follow-up):** কথা এখন দ্রুত স্বাভাবিক মানুষের গতিতে যায় (TTS style ~170 words/minute, playback 1.18× pitch ধরে রেখে, robot-এর মতো টোন/লম্বা বিরতি নয়, মাঝবাক্যে থামবে না — text শুধু sentence boundary-তে কাটা হয়; কাজ বলার পাশাপাশি চলতে থাকে, কথা শেষের অপেক্ষা করে না) আর উত্তর ছোট হয় যাতে Omni তাড়াতাড়ি বলা শুরু করে একটানা বলে। "প্ল্যান/নকশা বানাও" বললে এখন সত্যিকারের ডায়াগ্রাম তৈরি হয়: আগের screenshot-এর MEMORY/CHAT/SOUL/SETTING-এর মতো rectangular কার্ড, প্রতিটা নিজের জায়গায়, কার্ড-থেকে-কার্ড বাঁকা wire-এর মতো লাইন (সবুজ = যাওয়া হয়েছে, কাঁপতে থাকা amber = এখন চলছে, লাল blinking = fail), goal প্রথম কার্ডের ভেতরে আর সব text কার্ডের ভেতরে — উপরে কোনো text paragraph নেই; ডায়াগ্রাম auto খুলে যায় আর প্রতিটা ধাপ completed দেখায়।
- **কোনো canned/hard-coded কথা নয় + startup-এ সাথে সাথে বাংলা খবর (user follow-up):** কোডের ভেতরের সব fixed ack লাইন সরানো হয়েছে — "হ্যাঁ Mubarak Sir, এখনই করছি"-এর মতো কথা আর বলবে না; "কেমন আছো?" জিজ্ঞেস করলে সরাসরি উত্তরই বলবে, আর কাজ বললে চুপচাপ কাজটাই করবে (steer/approval-এর মতো আসল ঘটনার নিশ্চিতকরণ বাদে কোনো বানানো কথা নেই)। Startup-এ: RSS ফিডগুলো parallel fetch হয় (আগের sequential 6s×3-এর বদলে প্রায় সাথে সাথে), হেডলাইনগুলো পেলেই screen-এ চলে আসে, তারপর Gemini-র বাংলা অনুবাদ (বড় token budget + retry — আগের 900-token truncation-এ বাংলা ব্যর্থ হয়ে English fallback আসছিল) দিয়ে শিরোনাম বাংলায় বদলে যায় আর সংক্ষিপ্ত brief নিজে থেকে বলা শুরু হয় (app window-তে autoplay অনুমোদিত; browser-এ হলে প্রথম tap-এ sound unlock হয়ে pending brief বলা হয়)। Speech playback 1.25× করা হয়েছে এবং canned ack-এর round-trip সরানোয় আসল উত্তর এখন text-এর প্রায় সাথে সাথেই বলা শুরু হয়।
- **কোডে কোনো hard-coded বলা বাক্য নেই — সব কথা brain তৈরি করে (user follow-up):** Sir-এর চাপা নির্দেশ অনুযায়ী বলা (spoken) প্রতিটা লাইন এখন brain (Gemini) তৈরি করে: প্রশ্নের উত্তর সরাসরি brain-এর উত্তরই, কাজের কথা বললে brain বুঝে সাথে সাথে কাজ, শেষের reply-ও brain-এর। সরানো হয়েছে: start-ack-এর পর steer ack ("শুনেছি Mubarak Sir…" জাতীয় ৭টা লাইন), Guardian approval-এর template প্রশ্ন, checker-এর ৩ বার ব্যর্থতার template প্রশ্ন/উত্তর, plan-তৈরির fixed reply, stop-এর "থামিয়ে দিয়েছি" লাইন (এখন stop = সাথে সাথে চুপ, screen status-ই যথেষ্ট), long reply-এর লেজে লাগানো "বিস্তারিতটা লিখে দিয়েছি Sir" বাক্য, duplicate reply-তে লাগানো rotating closer বাক্য (এখন brain rephrase করে), startup brief-এর template সালাম ("শুভ সকাল Sir, Omni হাজির") আর English-titles fallback বাক্য। Brain লাইন না পেলে শুধু তথ্য-ভিত্তিক readout বলা হয় (goal/কারণ/error-এর আসল লেখা) — লেখা canned বাক্য কখনোই নয়। নতুন `GeminiPC.say_line()` + `Orchestrator._brain_say()` helper এই কাজ করে; startup-এ সালাম+শেষ আগমন+অসমাপ্ত কাজ+খবর এক brain লাইনেই আসে। Client-এর steer toast/transcript canned লাইনও সরানো (এখন Sir-এর নিজের কথাই screen-এ echo হয়)।
- **নকশা এখন inline side panel-এ, example diagram-এর স্টাইলে (user follow-up):** Sir-এর উদাহরণ ছবির মতো blueprint এখন আলাদা floating window/overlay নয় — একই HUD interface-এর ডান side-এ একটা dotted dark panel-এর ভেতরে থাকে (Agent Mode-এ দেখা যায়, Assistant Mode/float-এ লুকানো)। ভেতরে example-এর flow: USER TASK INPUT কার্ড → MAIN ORCHESTRATOR কার্ড (purple glow, ধাপ ভাগ/ওয়ার্কার তালিকা) → প্রতিটা ধাপের SUB-AGENT কার্ড (আইকন, worker নাম, status pill — Done সবুজ/RUNNING নীল pulse/Pending হলুদ/Failed লাল) → FINAL OUTPUT কার্ড (Ready pill, সম্পন্ন ধাপের হিসাব); কার্ডগুলো curved glowing wire দিয়ে যুক্ত, প্রান্তে dot — সবুজ = যাওয়া হয়েছে, নীল dash-flow = এখন চলছে, বেগুনি = orchestrator, লাল = fail। সব text কার্ডের ভেতরে; window resize-এ wire redraw হয়, নতুন কাজ এলে panel top-এ scroll হয়। পুরনো blueprint overlay ও plan-এ auto-open সরানো হয়েছে; architecture overlay আগের মতোই আছে।
- **Startup flow rework (Sir's device report: START AI চাপলে news বলত না, headline English থাকত, last visit/topic বলত না):** খবরের script + বাংলা title এখন brain-এর নিজের keepalive transport দিয়ে model fallback সহ যায় (আগের single-model raw call Sir-এর PC-তে চুপিচুপি fail হতো — এটাই আসল কারণ) + opening পুরোটা ONE brain call থেকে আসে rich context দিয়ে (daypart + ঠিক শেষ আগমন কবে/কতক্ষণ আগে + অসমাপ্ত কাজ + সাম্প্রতিক বিষয়) — মুখে বলা কিছুই hard-coded না, brain off থাকলে canned বাক্য নয়, নীরবতা। আর START AI চাপলে প্রথমে Omni brief বলবে, শেষ হলে তারপর শোনা শুরু — Sir-এর ঠিক চাওয়া flow। Headline আগের মতো সাথে সাথে আসে, পরে বাংলায় upgrade হয়।
- **Startup auto-speak + Bangla headlines, take 2 (Sir's second device report — screenshot: English headlines still, no speech on open):** the news brain call now mirrors agent.decide EXACTLY (system_instruction + responseMimeType json + thinking MINIMAL, per-model fast/standard configs) — the missing pieces made its reply unparseable on Sir's PC. Layered fallbacks: full JSON (speech+titles) → grounded-search headlines straight from Gemini when RSS is empty → plain spoken-text call → titles-only translation; every failure now lands in the LOG panel (NEWS line) instead of failing silently. Client: a complete brief auto-speaks the moment the app opens / brief lands (no START AI press needed; first tap anywhere also unlocks+speaks), and START AI never cuts a brief that is already speaking — listening begins when it ends. Headlines were never hard-coded: they are fetched live from RSS each launch (screenshot showed all-Al-Jazeera because the other feeds were unreachable/already-seen on that network).
- **Real-time step voice + Officer নাম + closed-loop diagram (user follow-up):** Sir-এর নতুন উদাহরণ অনুযায়ী diagram এখন closed-loop: USER • CLIENT কার্ড (ACTIVE pill) → OMNI Orchestrator (নম্বরযুক্ত দায়িত্ব: ধাপ ভাগ + ফল জমা) → SUB-AGENT কার্ডগুলো এখন **Officer** নামে (Browser/File/Code/App/Voice Officer — সব কাজে পারদর্শী বোঝায়; id/logic অপরিবর্তিত, শুধু display নাম), Completed pill, wire-এ ছোট label (Task Delegation / Completed Work), আর শেষে FINAL card থেকে সবুজ loop-back wire Sir-এর কার্ডে ফিরে যায় (Final Delivery to Sir)। **Real-time voice:** Agent Mode-এ নকশা তৈরি হলেই brain-তৈরি লাইনে বলবে, প্রতিটা ধাপ শেষ হলেই সাথে সাথে মুখে বলবে, checker সমস্যা হলে প্রথম ব্যর্থতাতেই বলবে (ঠিক করে আবার চেষ্টা করছি), ধাপ চূড়ান্ত ব্যর্থ হলে সেটাও বলবে — সবই brain-তৈরি কথা, FIFO announcer thread + client speech queue দিয়ে একটার পর একটা, মাঝবাক্যে কাটা ছাড়া, কাজ থামিয়ে নয় (async)। Assistant Mode-এ কোনো step announcement নেই — শুধু সরাসরি উত্তর। Brain লাইন না পেলে তথ্য readout (report/task) fallback।
- **জিজ্ঞাসা করা:** মাঝপথে সত্যিকারের দরকার হলে (কোন contact/file ঠিক বুঝতে না পারলে) OMNI নিজে ভয়েসে একটা ছোট প্রশ্ন করে থামবে — আপনি বললেই/লিখলেই উত্তর পেয়ে আবার এগিয়ে যাবে। বিপজ্জনক কাজের Guardian অনুমতিতেও মুখে "হ্যাঁ/না" বললেই উত্তর হবে।

### 🌐 Outside Link — ফোন থেকে কথা বলা ও PC control (সহজ Quick Tunnel)
- Settings → Mobile Remote → **🌐 ENABLE OUTSIDE LINK (HTTPS)** চাপলেই Cloudflare Quick Tunnel চালু হয়ে একটা লিংক দেখাবে (আগের মতোই — লিংকটা প্রতি start-এ নতুন হয়, কোনো setup/token লাগে না)।
- ফোনের browser-এ ওই লিংকটা খুলে **6-digit code** দিয়ে pair করুন — তারপর বিশ্বের যেকোনো জায়গা থেকে, mobile data-তেও:
  - **আপনি বলবেন, OMNI শুনবে** — START AI চেপে কথা বলুন (phone-এর mic HTTPS লিংকেই কাজ করে); কাজ চলাকালীন বললেও শুনবে (থামো / নতুন কাজ / এটাও করো)।
  - **OMNI বলবে, আপনি শুনবেন** — উত্তর real-time-এ chat ও voice দুটোতেই ফোনে আসবে; screen-এ টাইপ করলেও OMNI দেখে কাজ করবে।
  - Browser-এ SpeechRecognition না থাকলেও mic tap করে record → PC-তে transcribe হয়ে command হিসেবে যাবে (server-side STT fallback)।

### অন্যান্য
- Android `versionCode 2` — পুরনো অ্যাপের উপর update install হবে, ডাটা হারাবে না।
- PC-তে সাধারণ প্রশ্নে screenshot ছাড়াই দ্রুত উত্তর (আগে প্রতি প্রশ্নে স্ক্রিনশট round-trip অপেক্ষা করত)।
- PC barge-in (কথা বললেই থামানো) এখন Chat খোলা থাকলেও কাজ করে, আরো দ্রুত (150ms)।

---

## Run — PC (Windows)

1. ZIP extract করুন।
2. **`pc/START_OMNI_PC.bat` double-click করুন** (Python না থাকলে নিজে install হয়ে যাবে)।
3. প্রথমবার Gemini API key চাইলে দিন (free: https://aistudio.google.com/apikey) — `pc/.env`-এ সেভ হবে।
4. Chrome/Edge-এ OMNI খুলবে। **Voice-এর জন্য Chrome/Edge ব্যবহার করুন** (Web Speech API)।
   - `START AI` চাপলেই শুনতে শুরু করবে; আবার চাপলেই সাথে সাথে বন্ধ।
   - Female/Male/Orb বদলাতে অ্যাভাটার চিপে ক্লিক করুন — lip-sync দুটোতেই কাজ করে।

বিস্তারিত: [`pc/README_PC.md`](pc/README_PC.md)

## Run — Android

1. ZIP extract করুন।
2. **Android Studio**-তে ফোল্ডারটি Open করুন (প্রথমবার gradle sync/download হবে)।
3. প্রজেক্ট রুটে `.env` ফাইল তৈরি করে `GEMINI_API_KEY=আপনার_কী` দিন (`.env.example` দেখুন)।
4. ফোনে Run করুন। প্রথমবার: Microphone, Overlay, Accessibility permission দিন — তাহলেই hands-free কথা ও agent কাজ করবে।
   - `START AI` = চালু, আবার চাপলেই `STOP AI` = সাথে সাথে বন্ধ।
   - Female/Male সিলেক্ট করলেই lip-sync + blink + চুলের নাড়াচাড়া দেখা যাবে কথা বলার সময়।

> ⚠️ নিরাপত্তা: এই প্যাকেজে কোনো API key দেওয়া নেই। নিজের key কখনো ZIP/Chat-এ শেয়ার করবেন না।
> পুরনো v2 ZIP-এ `pc/.env` ছিল — ওই key ব্যবহার করে থাকলে নিরাপত্তার জন্য নতুন key তৈরি করে নিন।
