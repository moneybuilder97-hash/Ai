/* OMNI PC Web Client - Live Screen Share Preview Modal + Circuit HUD + Iron-Man SFX */
(() => {
  const isRemote = Boolean(window.__OMNI_REMOTE__);
  let token = (window.__OMNI_TOKEN__ && window.__OMNI_TOKEN__ !== "__OMNI_TOKEN__")
    ? window.__OMNI_TOKEN__
    : "";

  if (isRemote) {
    document.body.classList.add("is-remote");
    const savedRemote = localStorage.getItem("omni_remote_token") || "";
    if (!token && savedRemote) token = savedRemote;
  }

  function getHeaders(includeJson = true) {
    const h = { "X-Omni-Token": token };
    if (includeJson) h["Content-Type"] = "application/json";
    return h;
  }

  const THEMES = [
    { id: "JARVIS_CYAN", name: "Jarvis Cyan", p: "#00E5FF", s: "#2979FF", h: "#A8F9FF" },
    { id: "STARK_GOLD", name: "Stark Gold", p: "#FFB800", s: "#FF6D00", h: "#FFE57F" },
    { id: "QUANTUM_PURPLE", name: "Quantum Purple", p: "#B026FF", s: "#651FFF", h: "#E1B5FF" },
    { id: "EMERALD_MATRIX", name: "Emerald Matrix", p: "#00FF88", s: "#00BFA5", h: "#B9F6CA" },
    { id: "CRIMSON_FURY", name: "Crimson Fury", p: "#FF2A54", s: "#FF6B6B", h: "#FFB3C1" }
  ];
  let themeIdx = Number(localStorage.getItem("omni_theme_idx") || 0) % THEMES.length;

  // DOM Elements
  const phoneEl = document.getElementById("phone");
  const floatDragHandle = document.getElementById("floatDragHandle");
  const floatPinBtn = document.getElementById("floatPinBtn");
  const expandBtn = document.getElementById("expandBtn");
  const restartBtn = document.getElementById("restartBtn");
  const brandTag = document.getElementById("brandTag");
  const voiceMuteBtn = document.getElementById("voiceMuteBtn");
  const battText = document.getElementById("battText");
  const logBtn = document.getElementById("logBtn");
  const audioUnlockBanner = document.getElementById("audioUnlockBanner");

  const modesContainer = document.getElementById("modes");
  const liveCameraBtn = document.getElementById("liveCameraBtn");
  const shareScreenBtn = document.getElementById("shareScreenBtn");

  const transcriptCard = document.getElementById("transcriptCard");
  const pill = document.getElementById("pill");
  const pillText = document.getElementById("pillText");
  const transcriptOmni = document.getElementById("transcriptOmni");
  const transcriptYou = document.getElementById("transcriptYou");

  const circuitHub = document.getElementById("circuitHub");
  const circuitSvg = document.getElementById("circuitSvg");
  const nodeMemory = document.getElementById("nodeMemory");
  const nodeChat = document.getElementById("nodeChat");
  const nodeSoul = document.getElementById("nodeSoul");
  const nodeSetting = document.getElementById("nodeSetting");

  const avatarChips = document.getElementById("avatarChips");
  const holoCircle = document.getElementById("holoCircle");
  const orbCanvas = document.getElementById("orb");
  const avatarImg = document.getElementById("avatar");
  const avatarCanvas = document.getElementById("avatarCanvas");
  const startAiBtn = document.getElementById("startAiBtn");
  const startAiLabel = document.getElementById("startAiLabel");
  const mic = document.getElementById("mic");
  const floatBtn = document.getElementById("floatBtn");
  const floatChatBtn = document.getElementById("floatChatBtn");

  const cardTelemetry = document.getElementById("cardTelemetry");
  const cardSquad = document.getElementById("cardSquad");
  const squadContainer = document.getElementById("squad");
  const floatLive = document.getElementById("floatLive");
  const blueprintMini = document.getElementById("blueprintMini");
  const queueLine = document.getElementById("queueLine");
  const blueprintPanel = document.getElementById("blueprintPanel");
  const bp2Scroll = document.getElementById("bp2Scroll");
  const blueprintList = document.getElementById("blueprintList");
  const blueprintQueue = document.getElementById("blueprintQueue");
  const screenShareActivity = document.getElementById("screenShareActivity");
  let lastLiveText = "";

  // Modals
  const chatOverlay = document.getElementById("chatOverlay");
  const chatCloseBtn = document.getElementById("chatCloseBtn");
  const voiceBadge = document.getElementById("voiceBadge");
  const chat = document.getElementById("chat");
  const chatEmpty = document.getElementById("chatEmpty");
  const composer = document.getElementById("composer");
  const langBtn = document.getElementById("lang");
  const input = document.getElementById("input");
  const sendBtn = document.getElementById("send");
  const stopBtn = document.getElementById("stop");

  const screenShareOverlay = document.getElementById("screenShareOverlay");
  const screenShareImg = document.getElementById("screenShareImg");
  const screenShareStatus = document.getElementById("screenShareStatus");
  const screenShareCloseBtn = document.getElementById("screenShareCloseBtn");
  const screenShareRefreshBtn = document.getElementById("screenShareRefreshBtn");
  const screenShareAskBtn = document.getElementById("screenShareAskBtn");

  const logOverlay = document.getElementById("logOverlay");
  const logContainer = document.getElementById("log");
  const clearLogBtn = document.getElementById("clearLogBtn");
  const logCloseBtn = document.getElementById("logCloseBtn");

  const memoryOverlay = document.getElementById("memoryOverlay");
  const memoryNoteInput = document.getElementById("memoryNoteInput");
  const addMemoryBtn = document.getElementById("addMemoryBtn");
  const memoryList = document.getElementById("memoryList");
  const memoryCloseBtn = document.getElementById("memoryCloseBtn");

  const soulOverlay = document.getElementById("soulOverlay");
  const soulThemeChips = document.getElementById("soulThemeChips");
  const ttsModelSelect = document.getElementById("ttsModelSelect");
  const voiceGrid = document.getElementById("voiceGrid");
  const voiceStatus = document.getElementById("voiceStatus");
  const voicePreviewBtn = document.getElementById("voicePreviewBtn");
  const soulCloseBtn = document.getElementById("soulCloseBtn");
  const voiceSave = document.getElementById("voiceSave");

  const settingOverlay = document.getElementById("settingOverlay");
  const keyInput = document.getElementById("keyInput");
  const keySave = document.getElementById("keySave");
  const keyErr = document.getElementById("keyErr");
  const remoteQrImg = document.getElementById("remoteQrImg");
  const remotePinText = document.getElementById("remotePinText");
  const refreshPinBtn = document.getElementById("refreshPinBtn");
  const remoteUrlText = document.getElementById("remoteUrlText");
  const copyRemoteUrlBtn = document.getElementById("copyRemoteUrlBtn");
  const remoteLanInfo = document.getElementById("remoteLanInfo");
  const tunnelStatusText = document.getElementById("tunnelStatusText");
  const toggleTunnelBtn = document.getElementById("toggleTunnelBtn");
  const remoteSessionsText = document.getElementById("remoteSessionsText");
  const settingCloseBtn = document.getElementById("settingCloseBtn");

  const cameraOverlay = document.getElementById("cameraOverlay");
  const cameraVideo = document.getElementById("cameraVideo");
  const cameraStatus = document.getElementById("cameraStatus");
  const cameraCloseBtn = document.getElementById("cameraCloseBtn");

  const pinOverlay = document.getElementById("pinOverlay");
  const pinLoginInput = document.getElementById("pinLoginInput");
  const pinLoginErr = document.getElementById("pinLoginErr");
  const pinLoginBtn = document.getElementById("pinLoginBtn");

  const approveOverlay = document.getElementById("approveOverlay");
  const approveText = document.getElementById("approveText");
  const allowBtn = document.getElementById("allowBtn");
  const denyBtn = document.getElementById("denyBtn");
  const toast = document.getElementById("toast");

  if (isRemote && brandTag) brandTag.textContent = "MOBILE";

  let currentApprovalId = null;
  let voiceLang = "bn-BD";
  let recognition = null;
  let speechText = "";
  let speechTimer = null;
  const seenChat = new Set();
  const pendingVoice = new Set();
  const chatKey = (c) => `${c.role}|${c.t}|${c.text}`;
  let continuousMicMode = false;
  let isListening = false;
  let isBusy = false;
  let isSpeakingAudio = false; window.__omniSpeaking = false;
  const speechQueue = []; let speechQueueBusy = false;
  let speakingStartedAt = 0;
  let micRestartTimer = null;
  let currentMode = "ASSISTANT";
  let eventSource = null;
  let cameraStream = null;

  let isFloatMode = false;
  let isPinnedTopmost = true;
  let currentTunnelStatus = "OFF";

  const renderedKeys = [];
  const playedAudioIds = new Set();
  let pendingMobileAudioId = null;

  let currentTtsModel = "gemini-3.8-flash-lite-tts";
  let currentTtsVoice = "Fenrir";
  let currentPersonaGender = "orb";
  let draftTtsModel = currentTtsModel;
  let draftTtsVoice = currentTtsVoice;
  let voiceFilter = "ALL";
  let allModels = [];
  let allVoices = [];
  let isVoiceMuted = localStorage.getItem("omni_voice_muted") === "1";

  let activeAudioSource = null;
  let activeHtmlAudio = null;
  let activeHtmlAudioUrl = null;
  let activeTtsAbort = null;
  // Lip-sync: live analyser tapped into the TTS playback graph (real voice energy → mouth).
  let ttsAnalyser = null;
  let ttsAnalyserData = null;
  let avatarMouthOpen = 0;
  // Set when the user intentionally stops/pauses listening so the trailing
  // recognition "onend" event does NOT commit half-heard text as a command.
  let suppressNextCommit = false;
  let sessionFinalText = "";

  // =========================================================================
  // SHARED AUDIO CONTEXT + IRON MAN JARVIS SFX
  // =========================================================================
  let sharedAudioCtx = null;
  let sharedCompressor = null;
  let sharedNoiseBuf = null;
  let pendingStartupSpeechText = "";

  function getOrCreateAudioCtx(allowEvenIfMuted = false) {
    if (isVoiceMuted && !allowEvenIfMuted) return null;
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return null;
    if (!sharedAudioCtx) {
      try {
        sharedAudioCtx = new AudioCtx();
        const comp = sharedAudioCtx.createDynamicsCompressor();
        comp.threshold.value = -14;
        comp.knee.value = 18;
        comp.ratio.value = 5;
        comp.attack.value = 0.004;
        comp.release.value = 0.12;
        const g = sharedAudioCtx.createGain();
        g.gain.value = 0.94;
        comp.connect(g);
        g.connect(sharedAudioCtx.destination);
        sharedCompressor = comp;

        const len = Math.floor(sharedAudioCtx.sampleRate * 1.5);
        sharedNoiseBuf = sharedAudioCtx.createBuffer(1, len, sharedAudioCtx.sampleRate);
        const ch = sharedNoiseBuf.getChannelData(0);
        for (let i = 0; i < len; i++) ch[i] = Math.random() * 2 - 1;
      } catch (_) {
        return null;
      }
    }
    return sharedAudioCtx;
  }

  async function unlockAudioEngine() {
    const c = getOrCreateAudioCtx(true);
    if (!c) return false;
    if (c.state === "suspended") {
      try { await c.resume(); } catch (_) {}
    }
    if (c.state === "running") {
      if (audioUnlockBanner) audioUnlockBanner.hidden = true;
      if (pendingMobileAudioId && !isVoiceMuted) {
        const aid = pendingMobileAudioId;
        pendingMobileAudioId = null;
        playCachedAudio(aid);
      }
      if (pendingStartupSpeechText && !isVoiceMuted && !isBusy && !isSpeakingAudio) {
        const txt = pendingStartupSpeechText;
        pendingStartupSpeechText = "";
        speakStartupText(txt);
      }
      return true;
    }
    return false;
  }

  document.addEventListener("pointerdown", () => { unlockAudioEngine(); });
  document.addEventListener("keydown", () => { unlockAudioEngine(); });
  if (audioUnlockBanner) {
    audioUnlockBanner.addEventListener("click", async () => {
      await unlockAudioEngine();
      JarvisSfx.playUplinkConfirm();
    });
  }

  const JarvisSfx = (() => {
    let voiceIdx = 0;
    let wakeIdx = 0;
    let sleepIdx = 0;
    let scanIdx = 0;
    let portalIdx = 0;
    let clickIdx = 0;
    let typeIdx = 0;
    let scrollIdx = 0;
    let morphIdx = 0;
    let lastScanAt = 0;

    function readyCtx() {
      if (isVoiceMuted) return null;
      const c = getOrCreateAudioCtx(false);
      if (!c) return null;
      if (c.state === "suspended") c.resume().catch(() => {});
      return c;
    }

    // Phase 5 SFX: user volume (Settings slider) + ducking under OMNI's voice.
    let sfxVolume = 0.7;
    function setSfxVolume(v) { sfxVolume = Math.max(0, Math.min(1, Number(v) || 0)); }
    function duckFactor() { try { return window.__omniSpeaking ? 0.3 : 1; } catch (_) { return 1; } }
    function volPeak(peak) { return peak * sfxVolume * duckFactor(); }
    function vary() { return 0.97 + Math.random() * 0.06; }  // slight pitch change every play

    function tone(c, type, f0, f1, offset, dur, peak) {
      const t0 = c.currentTime + offset;
      const t1 = t0 + Math.max(0.03, dur);
      const osc = c.createOscillator();
      const gain = c.createGain();
      osc.type = type;
      osc.frequency.setValueAtTime(Math.max(32, f0), t0);
      if (f1 !== f0) osc.frequency.exponentialRampToValueAtTime(Math.max(32, f1), t1);
      gain.gain.setValueAtTime(0.0001, t0);
      gain.gain.linearRampToValueAtTime(volPeak(peak), t0 + Math.min(0.016, dur * 0.28));
      gain.gain.exponentialRampToValueAtTime(0.0001, t1);
      osc.connect(gain);
      gain.connect(sharedCompressor || c.destination);
      osc.start(t0);
      osc.stop(t1 + 0.02);
    }

    function fmBell(c, carrierHz, modHz, modDepth, offset, dur, peak) {
      const t0 = c.currentTime + offset;
      const t1 = t0 + Math.max(0.04, dur);
      const carrier = c.createOscillator();
      const mod = c.createOscillator();
      const modGain = c.createGain();
      const outGain = c.createGain();
      carrier.type = "sine";
      carrier.frequency.setValueAtTime(carrierHz, t0);
      mod.type = "sine";
      mod.frequency.setValueAtTime(modHz, t0);
      modGain.gain.setValueAtTime(modDepth, t0);
      modGain.gain.exponentialRampToValueAtTime(1, t1);
      outGain.gain.setValueAtTime(0.0001, t0);
      outGain.gain.linearRampToValueAtTime(volPeak(peak), t0 + 0.012);
      outGain.gain.exponentialRampToValueAtTime(0.0001, t1);
      mod.connect(modGain);
      modGain.connect(carrier.frequency);
      carrier.connect(outGain);
      outGain.connect(sharedCompressor || c.destination);
      mod.start(t0);
      carrier.start(t0);
      mod.stop(t1 + 0.02);
      carrier.stop(t1 + 0.02);
    }

    function whoosh(c, fStart, fEnd, qVal, offset, dur, peak) {
      if (!sharedNoiseBuf) return;
      const t0 = c.currentTime + offset;
      const t1 = t0 + Math.max(0.05, dur);
      const src = c.createBufferSource();
      src.buffer = sharedNoiseBuf;
      const filter = c.createBiquadFilter();
      filter.type = "bandpass";
      filter.Q.setValueAtTime(qVal, t0);
      filter.frequency.setValueAtTime(Math.max(80, fStart), t0);
      filter.frequency.exponentialRampToValueAtTime(Math.max(80, fEnd), t1);
      const gain = c.createGain();
      gain.gain.setValueAtTime(0.0001, t0);
      gain.gain.linearRampToValueAtTime(volPeak(peak), t0 + dur * 0.35);
      gain.gain.exponentialRampToValueAtTime(0.0001, t1);
      src.connect(filter);
      filter.connect(gain);
      gain.connect(sharedCompressor || c.destination);
      src.start(t0);
      src.stop(t1 + 0.02);
    }

    function playVoiceComm() {
      const c = readyCtx();
      if (!c) return;
      const v = voiceIdx % 5;
      voiceIdx++;
      if (v === 0) {
        tone(c, "sine", 110, 130, 0.0, 0.26, 0.20);
        fmBell(c, 587.3, 880, 140, 0.01, 0.15, 0.15);
      } else if (v === 1) {
        whoosh(c, 450, 2200, 5.5, 0.0, 0.17, 0.13);
        tone(c, "triangle", 146.8, 164.8, 0.0, 0.24, 0.15);
      } else if (v === 2) {
        tone(c, "sine", 98, 120, 0.0, 0.22, 0.18);
        [523.3, 659.3, 784.0, 1046.5].forEach((hz, i) => fmBell(c, hz, hz * 1.5, 90, i * 0.04, 0.13, 0.13));
      } else if (v === 3) {
        tone(c, "sine", 130.8, 130.8, 0.0, 0.22, 0.18);
        fmBell(c, 932.3, 1864, 170, 0.02, 0.11, 0.15);
      } else {
        whoosh(c, 1800, 620, 4.5, 0.0, 0.15, 0.12);
        tone(c, "sine", 164.8, 220.0, 0.0, 0.22, 0.17);
      }
    }

    function playMicWake() {
      const c = readyCtx();
      if (!c) return;
      whoosh(c, 320, 2800, 4.5, 0.0, 0.22, 0.17);
      tone(c, "sine", 110, 240, 0.0, 0.24, 0.21);
    }

    function playMicSleep() {
      const c = readyCtx();
      if (!c) return;
      whoosh(c, 2200, 280, 4.5, 0.0, 0.25, 0.15);
      tone(c, "sine", 780, 160, 0.0, 0.25, 0.19);
    }

    function playScanPulse() {
      const c = readyCtx();
      if (!c) return;
      const now = performance.now();
      if (now - lastScanAt < 450) return;
      lastScanAt = now;
      [1080, 1440, 1860].forEach((hz, i) => tone(c, "sine", hz, hz * 1.08, i * 0.055, 0.06, 0.13));
    }

    function playPortalOpen() {
      const c = readyCtx();
      if (!c) return;
      whoosh(c, 260, 3400, 3.8, 0.0, 0.28, 0.19);
      tone(c, "sine", 95, 190, 0.0, 0.28, 0.22);
    }

    function playClickBlip() {
      const c = readyCtx();
      if (!c) return;
      tone(c, "sine", 1380, 2070, 180, 0.0, 0.07, 0.16);
    }

    function playTypeChime() {
      const c = readyCtx();
      if (!c) return;
      tone(c, "sine", 1046, 1180, 0.0, 0.04, 0.045);
    }

    function playScrollGlide() {
      const c = readyCtx();
      if (!c) return;
      whoosh(c, 1800, 380, 4.0, 0.0, 0.20, 0.17);
    }

    function playHoloMorph() {
      const c = readyCtx();
      if (!c) return;
      whoosh(c, 280, 1900, 4.5, 0.0, 0.26, 0.17);
    }

    function playGuardianAlert() {
      const c = readyCtx();
      if (!c) return;
      tone(c, "sine", 95, 75, 0.0, 0.34, 0.20);
      fmBell(c, 880, 660, 220, 0.0, 0.14, 0.18);
    }

    function playUplinkConfirm() {
      const c = readyCtx();
      if (!c) return;
      fmBell(c, 659.3, 988, 120, 0.0, 0.11, 0.15);
      fmBell(c, 1318.5, 1978, 140, 0.14, 0.20, 0.16);
    }

    function playStartupHumm() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sine", 52 * v, 104 * v, 0.0, 1.1, 0.16);
      whoosh(c, 240, 2600, 3.5, 0.15, 0.8, 0.05);
      tone(c, "sine", 880 * v, 1320 * v, 0.55, 0.45, 0.045);
    }
    function playScanSweep() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "square", 1500 * v, 1500 * v, 0.0, 0.05, 0.035);
      tone(c, "square", 1700 * v, 1700 * v, 0.11, 0.05, 0.035);
      tone(c, "square", 1900 * v, 1900 * v, 0.22, 0.05, 0.035);
      whoosh(c, 500, 3000, 4.5, 0.3, 0.5, 0.06);
    }
    function playPlanBeep(stepIdx) {
      const c = readyCtx(); if (!c) return; const v = vary();
      const base = 1050 + Math.min(6, Number(stepIdx) || 0) * 90;
      tone(c, "sine", base * v, base * 1.25 * v, 0.0, 0.09, 0.07);
    }
    function playMeetingChime() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sine", 880 * v, 880 * v, 0.0, 0.22, 0.08);
      tone(c, "sine", 659 * v, 659 * v, 0.16, 0.3, 0.08);
      [1318, 1568, 2093].forEach((hz, i) => tone(c, "sine", hz * v, hz * v, 0.3 + i * 0.07, 0.12, 0.04));
    }
    function playTravelWhoosh(ret) {
      const c = readyCtx(); if (!c) return; const v = vary();
      if (ret) whoosh(c, 2600 * v, 320, 5.0, 0.0, 0.5, 0.055);
      else whoosh(c, 320, 2600 * v, 5.0, 0.0, 0.5, 0.055);
    }
    function playSplitClicks() {
      const c = readyCtx(); if (!c) return; const v = vary();
      for (let i = 0; i < 3; i++) tone(c, "square", 2100 * v, 1900 * v, i * 0.07, 0.035, 0.04);
      tone(c, "sine", 1244 * v, 1244 * v, 0.24, 0.1, 0.05);
    }
    function playTypeTok() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "triangle", 920 * v, 610 * v, 0.0, 0.045, 0.035);
    }
    function playMouseClick() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sine", 2350 * v, 2100 * v, 0.0, 0.035, 0.05);
    }
    function playBrowserSearch() {
      const c = readyCtx(); if (!c) return; const v = vary();
      whoosh(c, 700, 1800, 6.0, 0.0, 0.22, 0.035);
      whoosh(c, 900, 2200, 6.0, 0.18, 0.22, 0.03);
      tone(c, "sine", 1568 * v, 1568 * v, 0.42, 0.12, 0.045);
    }
    function playMemorySave() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sine", 92 * v, 52 * v, 0.0, 0.28, 0.13);
      tone(c, "square", 2900 * v, 2600 * v, 0.2, 0.04, 0.045);
    }
    function playCheckerOk() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sine", 1318 * v, 1318 * v, 0.0, 0.1, 0.06);
      tone(c, "sine", 1760 * v, 1760 * v, 0.09, 0.14, 0.06);
    }
    function playCheckerFail() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sawtooth", 233 * v, 185 * v, 0.0, 0.26, 0.035);
    }
    function playFixSweep() {
      const c = readyCtx(); if (!c) return; const v = vary();
      whoosh(c, 2800, 380, 4.0, 0.0, 0.45, 0.05);
      tone(c, "sine", 1568 * v, 1568 * v, 0.42, 0.14, 0.055);
    }
    function playNewsBoom() {
      const c = readyCtx(); if (!c) return; const v = vary();
      tone(c, "sine", 74 * v, 46 * v, 0.0, 0.3, 0.11);
    }
    function playDoneMelody() {
      const c = readyCtx(); if (!c) return; const v = vary();
      [1046, 1318, 1568].forEach((hz, i) => tone(c, "sine", hz * v, hz * v, i * 0.09, 0.16, 0.055));
      tone(c, "sine", 65 * v, 82 * v, 0.3, 0.5, 0.05);
    }

    return {
      playVoiceComm, playMicWake, playMicSleep, playScanPulse,
      playPortalOpen, playClickBlip, playTypeChime, playScrollGlide,
      playHoloMorph, playGuardianAlert, playUplinkConfirm,
      playStartupHumm, playScanSweep, playPlanBeep, playMeetingChime,
      playTravelWhoosh, playSplitClicks, playTypeTok, playMouseClick,
      playBrowserSearch, playMemorySave, playCheckerOk, playCheckerFail,
      playFixSweep, playNewsBoom, playDoneMelody, setSfxVolume
    };
  })();

  // ---- CIRCUIT TRACES RENDERER ----
  const TRACE_COLORS = ["#00E5FF", "#FF9100", "#00E676", "#90A4AE"];

  function drawCircuitTraces() {
    if (!circuitSvg || !circuitHub || !holoCircle) return;
    if (isFloatMode) { circuitSvg.innerHTML = ""; return; }
    const hubRect = circuitHub.getBoundingClientRect();
    const circleRect = holoCircle.getBoundingClientRect();
    if (hubRect.width < 20 || circleRect.width < 20) return;

    const nodes = [nodeMemory, nodeChat, nodeSoul, nodeSetting];
    const cx = circleRect.left + circleRect.width * 0.5 - hubRect.left;
    const cy = circleRect.top + circleRect.height * 0.5 - hubRect.top;
    const r = circleRect.width * 0.5;
    const anglesDeg = [-145, -162, 162, 145];

    let svgMarkup = "";
    nodes.forEach((nodeEl, i) => {
      if (!nodeEl) return;
      const nr = nodeEl.getBoundingClientRect();
      const sx = nr.right - hubRect.left;
      const sy = nr.top + nr.height * 0.5 - hubRect.top;
      const rad = (anglesDeg[i] * Math.PI) / 180;
      const ex = cx + Math.cos(rad) * r;
      const ey = cy + Math.sin(rad) * r;
      const dx = Math.max(10, ex - sx);
      const m1x = sx + dx * 0.36;
      const m2x = sx + dx * 0.68;
      const d = `M ${sx.toFixed(1)} ${sy.toFixed(1)} L ${m1x.toFixed(1)} ${sy.toFixed(1)} L ${m2x.toFixed(1)} ${ey.toFixed(1)} L ${ex.toFixed(1)} ${ey.toFixed(1)}`;
      const col = TRACE_COLORS[i];

      svgMarkup += `<path d="${d}" fill="none" stroke="${col}" stroke-opacity="0.22" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>`;
      svgMarkup += `<path d="${d}" fill="none" stroke="${col}" stroke-opacity="0.85" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>`;
      svgMarkup += `<circle r="3" fill="${col}"><animateMotion dur="2.2s" begin="${(i * 0.45).toFixed(2)}s" repeatCount="indefinite" path="${d}"/></circle>`;
    });
    circuitSvg.innerHTML = svgMarkup;
  }

  // ---- 3D ORB RENDERER ----
  const orbCtx = orbCanvas.getContext("2d");
  let orbParticles = [];
  const PARTICLE_COUNT = 580;

  function initOrb() {
    orbParticles = [];
    const golden = Math.PI * (3 - Math.sqrt(5));
    const pal = ["#00E5FF", "#FF9100", "#38BDF8", "#F43F5E", "#00E676", "#00E5FF", "#38BDF8"];
    for (let i = 0; i < PARTICLE_COUNT; i++) {
      const norm = i / (PARTICLE_COUNT - 1);
      const y = 1 - norm * 2;
      const r = Math.sqrt(Math.max(0, 1 - y * y));
      const theta = golden * i;
      const shell = 0.95 + Math.random() * 0.06;
      orbParticles.push({
        x: Math.cos(theta) * r * shell,
        y: y * shell,
        z: Math.sin(theta) * r * shell,
        color: pal[i % pal.length],
        sizeWeight: Math.random(),
        phase: Math.random() * Math.PI * 2,
        isHalo: i % 4 === 0
      });
    }
  }

  function resizeOrb() {
    const parent = orbCanvas.parentElement;
    if (!parent) return;
    const rect = parent.getBoundingClientRect();
    const dpr = window.devicePixelRatio || 1;
    if (rect.width > 0 && rect.height > 0) {
      orbCanvas.width = rect.width * dpr;
      orbCanvas.height = rect.height * dpr;
    }
    drawCircuitTraces();
  }
  window.addEventListener("resize", resizeOrb);

  let orbTime = 0;
  function renderOrb() {
    const w = orbCanvas.width;
    const h = orbCanvas.height;
    orbTime += 0.016;
    if (w > 0 && h > 0) {
      orbCtx.clearRect(0, 0, w, h);
      if (avatarImg.hidden) {
        const cx = w / 2;
        const cy = h / 2;
        const voiceBoost = isSpeakingAudio ? 0.12 : (isListening ? 0.06 : 0);
        const radius = Math.min(w, h) * (0.32 + voiceBoost * 0.15);
        const spin = isSpeakingAudio ? 0.65 : (isListening ? 0.42 : 0.25);
        const rotY = orbTime * spin;
        const rotX = 0.10 + 0.06 * Math.sin(orbTime * 0.35);
        const cosY = Math.cos(rotY);
        const sinY = Math.sin(rotY);
        const cosX = Math.cos(rotX);
        const sinX = Math.sin(rotX);

        const minDot = Math.max(1.0, w * 0.0035);
        const maxDot = Math.max(2.2, w * 0.0078);

        const projected = new Array(orbParticles.length);
        for (let i = 0; i < orbParticles.length; i++) {
          const p = orbParticles[i];
          const pulse = 1 + (isSpeakingAudio ? 0.08 * Math.sin(orbTime * 6 + p.phase) : 0.015 * Math.sin(orbTime * 1.5 + p.phase));
          const px0 = p.x * pulse;
          const py0 = p.y * pulse;
          const pz0 = p.z * pulse;
          const rx = px0 * cosY + pz0 * sinY;
          const rz1 = -px0 * sinY + pz0 * cosY;
          const ry = py0 * cosX - rz1 * sinX;
          const rz = py0 * sinX + rz1 * cosX;
          const persp = 1 / (1 - rz * 0.14);
          const zNorm = Math.max(0, Math.min(1, (rz + 1.02) / 2.04));
          const twinkle = 0.85 + 0.15 * Math.sin(orbTime * 2 + p.phase);
          const alpha = Math.max(0.18, Math.min(1, (0.22 + 0.76 * zNorm * zNorm) * twinkle));
          const rad = (minDot + (maxDot - minDot) * (0.35 * p.sizeWeight + 0.65 * zNorm)) * persp;
          projected[i] = { x: cx + rx * radius * persp, y: cy + ry * radius * persp, z: rz, rad, alpha, color: p.color, halo: p.isHalo };
        }
        projected.sort((a, b) => a.z - b.z);

        for (let i = 0; i < projected.length; i++) {
          const pt = projected[i];
          orbCtx.fillStyle = pt.color;
          if (pt.halo || pt.z > 0.45) {
            orbCtx.globalAlpha = pt.alpha * 0.24;
            orbCtx.beginPath();
            orbCtx.arc(pt.x, pt.y, pt.rad * 1.9, 0, Math.PI * 2);
            orbCtx.fill();
          }
          orbCtx.globalAlpha = pt.alpha;
          orbCtx.beginPath();
          orbCtx.arc(pt.x, pt.y, pt.rad, 0, Math.PI * 2);
          orbCtx.fill();
        }
        orbCtx.globalAlpha = 1;
      }
    }
    if (avatarCanvas && !avatarCanvas.hidden) drawAvatarFrame();
    requestAnimationFrame(renderOrb);
  }

  // ---- AVATAR RENDERER: natural lip-sync (real voice energy), eye blink,
  // ---- subtle head sway + breathing and a gentle hair-shimmer breeze.
  // Rig coordinates measured on the actual portrait images (fractions of image size).
  const AVATAR_RIGS = {
    "aria.jpg": {
      eyeL: [0.552, 0.311], eyeR: [0.645, 0.313], eyeRx: 0.030, eyeRy: 0.016,
      mouth: [0.610, 0.434], mouthRx: 0.037, mouthRy: 0.014, chinY: 0.488,
      hair: [0.05, 0.09, 0.60, 0.70],
    },
    "archer.jpg": {
      eyeL: [0.532, 0.386], eyeR: [0.635, 0.379], eyeRx: 0.032, eyeRy: 0.017,
      mouth: [0.604, 0.500], mouthRx: 0.041, mouthRy: 0.015, chinY: 0.575,
      hair: [0.17, 0.07, 0.81, 0.42],
    },
  };
  let avatarFile = "aria.jpg";
  const avtCtx = avatarCanvas ? avatarCanvas.getContext("2d") : null;
  const blinkAnim = { nextAt: 0, start: -1, dur: 185, again: false };

  function scheduleNextBlink(now, quick) {
    blinkAnim.start = -1;
    blinkAnim.nextAt = now + (quick ? 260 + Math.random() * 140 : 2300 + Math.random() * 2500);
  }
  function currentBlink(now) {
    if (blinkAnim.start < 0) {
      if (!blinkAnim.nextAt) blinkAnim.nextAt = now + 1800;
      if (now >= blinkAnim.nextAt) { blinkAnim.start = now; blinkAnim.dur = 165 + Math.random() * 50; }
      else return 0;
    }
    const p = (now - blinkAnim.start) / blinkAnim.dur;
    if (p >= 1) {
      const wasDouble = blinkAnim.again;
      blinkAnim.again = false;
      // Occasionally a soft second blink follows the first, like a real person.
      scheduleNextBlink(now, wasDouble === false && Math.random() < 0.16 ? true : false);
      if (Math.random() < 0.16) blinkAnim.again = true;
      return 0;
    }
    if (p < 0.42) return Math.sin((p / 0.42) * Math.PI * 0.5);
    if (p < 0.55) return 1;
    return Math.cos(((p - 0.55) / 0.45) * Math.PI * 0.5);
  }

  function voiceEnergyNow(t) {
    let e = 0;
    if (ttsAnalyser && ttsAnalyserData) {
      ttsAnalyser.getByteTimeDomainData(ttsAnalyserData);
      let sum = 0;
      for (let i = 0; i < ttsAnalyserData.length; i++) {
        const n = (ttsAnalyserData[i] - 128) / 128;
        sum += n * n;
      }
      e = Math.min(1, Math.sqrt(sum / ttsAnalyserData.length) * 3.4);
    } else if (isSpeakingAudio) {
      // Fallback (HTML-audio path): gentle syllable-like flutter while speaking.
      e = 0.55 + 0.30 * Math.sin(t * 13.7) * Math.cos(t * 8.9);
    }
    const rate = e > avatarMouthOpen ? 0.55 : 0.30;
    avatarMouthOpen += (e - avatarMouthOpen) * rate;
    if (avatarMouthOpen < 0.015) avatarMouthOpen = 0;
    return avatarMouthOpen;
  }

  function resizeAvatarCanvas() {
    if (!avatarCanvas || !avtCtx) return;
    const parent = avatarCanvas.parentElement;
    if (!parent) return;
    const rect = parent.getBoundingClientRect();
    if (rect.width < 4 || rect.height < 4) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    avatarCanvas.width = Math.round(rect.width * dpr);
    avatarCanvas.height = Math.round(rect.height * dpr);
  }
  window.addEventListener("resize", resizeAvatarCanvas);

  function drawAvatarFrame() {
    if (!avtCtx || avatarImg.hidden || !avatarImg.complete || avatarImg.naturalWidth < 4) return;
    const W = avatarCanvas.width, H = avatarCanvas.height;
    if (W < 8 || H < 8) { resizeAvatarCanvas(); return; }
    const now = performance.now();
    const t = now / 1000;
    const rig = AVATAR_RIGS[avatarFile] || AVATAR_RIGS["aria.jpg"];
    const iw = avatarImg.naturalWidth, ih = avatarImg.naturalHeight;
    // Oversize slightly so the sway/shimmer never reveals the canvas edge.
    const s = Math.max(W / iw, H / ih) * 1.05;
    const dw = iw * s, dh = ih * s;
    const x0 = (W - dw) / 2, y0 = (H - dh) / 2;
    const open = Math.min(1, voiceEnergyNow(t) * 1.15);
    const blink = currentBlink(now);

    avtCtx.clearRect(0, 0, W, H);
    avtCtx.save();
    // Calm, barely-there head sway + breathing (same for Female and Male).
    const sway = Math.sin(t * 0.45) * 0.006 + Math.sin(t * 0.23 + 1.7) * 0.004;
    const breathY = Math.sin(t * 1.35) * H * 0.0022;
    avtCtx.translate(W / 2, H / 2 + breathY);
    avtCtx.rotate(sway);
    avtCtx.scale(1 + Math.sin(t * 1.35) * 0.0025, 1 + Math.cos(t * 1.35) * 0.0025);
    avtCtx.translate(-W / 2, -H / 2);
    avtCtx.globalAlpha = 0.96;
    avtCtx.drawImage(avatarImg, x0, y0, dw, dh);
    avtCtx.globalAlpha = 1;

    // Hair breeze: a soft additive redraw of just the hair region, drifting a few px.
    const hx0 = x0 + rig.hair[0] * dw, hy0 = y0 + rig.hair[1] * dh;
    const hx1 = x0 + rig.hair[2] * dw, hy1 = y0 + rig.hair[3] * dh;
    const hdx = Math.sin(t * 1.25) * dw * 0.0035;
    const hdy = Math.cos(t * 0.85 + 0.6) * dh * 0.0018;
    avtCtx.save();
    avtCtx.beginPath();
    avtCtx.ellipse((hx0 + hx1) / 2, (hy0 + hy1) / 2, Math.max(4, (hx1 - hx0) / 2), Math.max(4, (hy1 - hy0) / 2), 0, 0, Math.PI * 2);
    avtCtx.clip();
    avtCtx.globalCompositeOperation = "lighter";
    avtCtx.globalAlpha = 0.09;
    avtCtx.drawImage(avatarImg, x0 + hdx, y0 + hdy, dw, dh);
    avtCtx.restore();
    avtCtx.globalCompositeOperation = "source-over";
    avtCtx.globalAlpha = 1;

    const mx = x0 + rig.mouth[0] * dw, my = y0 + rig.mouth[1] * dh;
    const mrxBase = rig.mouthRx * dw, mryBase = rig.mouthRy * dh;

    // Jaw/chin drop while speaking: shift the lower-face slice down a touch.
    if (open > 0.05) {
      const jawDy = open * mryBase * 0.85;
      avtCtx.save();
      avtCtx.beginPath();
      avtCtx.rect(mx - mrxBase * 2.1, my + 1, mrxBase * 4.2, Math.max(2, (rig.chinY - rig.mouth[1]) * dh));
      avtCtx.clip();
      avtCtx.drawImage(avatarImg, x0, y0 + jawDy, dw, dh);
      avtCtx.restore();
    }

    // Mouth cavity + teeth hint, sized by the real voice energy.
    if (open > 0.03) {
      const mrx = Math.max(2, mrxBase * (0.72 + open * 0.30));
      const mry = Math.max(1.2, mryBase * (0.14 + open * 1.05));
      const grad = avtCtx.createLinearGradient(mx, my - mry, mx, my + mry);
      grad.addColorStop(0, "rgba(6,24,32,0.92)");
      grad.addColorStop(1, "rgba(2,8,13,0.96)");
      avtCtx.fillStyle = grad;
      avtCtx.beginPath();
      avtCtx.ellipse(mx, my + mry * 0.25, mrx, mry, 0, 0, Math.PI * 2);
      avtCtx.fill();
      if (open > 0.42) {
        avtCtx.fillStyle = `rgba(205,238,252,${((open - 0.42) * 1.4).toFixed(3)})`;
        avtCtx.beginPath();
        avtCtx.ellipse(mx, my - mry * 0.18, mrx * 0.62, mry * 0.42, 0, 0, Math.PI * 2);
        avtCtx.fill();
      }
    }
    // Natural lip line (always present, opens subtly with speech).
    avtCtx.strokeStyle = `rgba(165,228,248,${(0.16 + open * 0.14).toFixed(3)})`;
    avtCtx.lineWidth = Math.max(1, dh * 0.0035);
    avtCtx.lineCap = "round";
    avtCtx.beginPath();
    avtCtx.moveTo(mx - mrxBase * 0.85, my);
    avtCtx.quadraticCurveTo(mx, my + mryBase * (0.22 + open * 0.30), mx + mrxBase * 0.85, my);
    avtCtx.stroke();

    // Eye blink: soft lid shadow sweeps down over each eye + a faint lash line at full close.
    if (blink > 0.02) {
      [rig.eyeL, rig.eyeR].forEach(([exF, eyF]) => {
        const ex = x0 + exF * dw, ey = y0 + eyF * dh;
        const erx = rig.eyeRx * dw * 1.30;
        const ery = rig.eyeRy * dh * (0.9 + blink * 1.6);
        avtCtx.fillStyle = `rgba(3,15,21,${(blink * 0.72).toFixed(3)})`;
        avtCtx.beginPath();
        avtCtx.ellipse(ex, ey, erx, ery, 0, 0, Math.PI * 2);
        avtCtx.fill();
        if (blink > 0.55) {
          avtCtx.strokeStyle = `rgba(150,225,245,${((blink - 0.55) * 0.55).toFixed(3)})`;
          avtCtx.lineWidth = Math.max(1, dh * 0.004);
          avtCtx.beginPath();
          avtCtx.moveTo(ex - erx * 0.72, ey + ery * 0.08);
          avtCtx.quadraticCurveTo(ex, ey + ery * 0.62, ex + erx * 0.72, ey + ery * 0.08);
          avtCtx.stroke();
        }
      });
    }

    avtCtx.restore();
  }

  // ---- AVATAR SWITCHER ----
  avatarImg.addEventListener("error", () => {
    const file = avatarImg.dataset.file || "aria.jpg";
    if (!avatarImg.dataset.triedFallback) {
      avatarImg.dataset.triedFallback = "1";
      avatarImg.src = avatarImg.src.includes("/img/") ? "/" + file : "/img/" + file;
    }
  });
  avatarImg.addEventListener("load", () => resizeAvatarCanvas());

  function applyAvatarSelection(av) {
    if (av === "ORB") {
      avatarImg.hidden = true;
      if (avatarCanvas) avatarCanvas.hidden = true;
      avatarImg.style.visibility = "";
      resizeOrb();
      return;
    }
    avatarFile = av;
    avatarImg.dataset.file = av;
    delete avatarImg.dataset.triedFallback;
    avatarImg.src = "/" + av;
    avatarImg.hidden = false;
    if (avtCtx && avatarCanvas) {
      // The canvas now paints the portrait (with animation); the <img> is only its source.
      avatarCanvas.hidden = false;
      avatarImg.style.visibility = "hidden";
      resizeAvatarCanvas();
    }
  }

  avatarChips.addEventListener("click", (e) => {
    const btn = e.target.closest("button");
    if (!btn) return;
    JarvisSfx.playHoloMorph();
    avatarChips.querySelectorAll("button").forEach((b) => b.classList.remove("on"));
    btn.classList.add("on");
    const av = btn.dataset.av;
    try { localStorage.setItem("omni_avatar", av); } catch (_) {}
    applyAvatarSelection(av);
  });

  // Restore the last chosen avatar (Female / Male lip-sync works for both).
  try {
    const savedAv = localStorage.getItem("omni_avatar");
    if (savedAv === "aria.jpg" || savedAv === "archer.jpg") {
      avatarChips.querySelectorAll("button").forEach((b) => b.classList.toggle("on", b.dataset.av === savedAv));
      applyAvatarSelection(savedAv);
    }
  } catch (_) {}

  // ---- MODAL OPENERS & CLOSERS (100% FIXED) ----
  function openChatModal() {
    JarvisSfx.playClickBlip();
    chatOverlay.hidden = false;
    chat.scrollTop = chat.scrollHeight;
    setTimeout(() => input.focus(), 60);
  }
  function closeChatModal() {
    JarvisSfx.playClickBlip();
    chatOverlay.hidden = true;
    scheduleMicRestart(240);
  }

  if (nodeChat) nodeChat.addEventListener("click", openChatModal);
  if (transcriptCard) transcriptCard.addEventListener("click", openChatModal);
  if (chatCloseBtn) chatCloseBtn.addEventListener("click", closeChatModal);
  if (floatChatBtn) floatChatBtn.addEventListener("click", openChatModal);

  // Memory Modal
  function getMemories() {
    try { return JSON.parse(localStorage.getItem("omni_pc_memories") || "[]"); } catch (_) { return []; }
  }
  function saveMemories(list) { localStorage.setItem("omni_pc_memories", JSON.stringify(list)); }
  function renderMemories() {
    if (!memoryList) return;
    const list = getMemories();
    memoryList.innerHTML = "";
    if (!list.length) {
      memoryList.innerHTML = `<div style="color:var(--t3);font-size:13px;text-align:center;padding:16px;">এখনো কোনো মেমোরি সেভ করা হয়নি।</div>`;
      return;
    }
    list.forEach((item, idx) => {
      const row = document.createElement("div");
      row.className = "memory-item";
      row.innerHTML = `<span>${escapeHtml(item)}</span><button class="btn ghost small-btn" type="button">✕</button>`;
      row.querySelector("button").addEventListener("click", () => {
        JarvisSfx.playClickBlip();
        const cur = getMemories(); cur.splice(idx, 1); saveMemories(cur); renderMemories();
      });
      memoryList.appendChild(row);
    });
  }
  if (nodeMemory) {
    nodeMemory.addEventListener("click", () => {
      JarvisSfx.playClickBlip(); renderMemories(); memoryOverlay.hidden = false;
    });
  }
  if (addMemoryBtn) {
    addMemoryBtn.addEventListener("click", () => {
      const val = (memoryNoteInput.value || "").trim();
      if (!val) return;
      const cur = getMemories(); cur.unshift(val); saveMemories(cur.slice(0, 50));
      memoryNoteInput.value = ""; JarvisSfx.playUplinkConfirm(); renderMemories();
    });
  }
  if (memoryCloseBtn) memoryCloseBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); memoryOverlay.hidden = true; });

  // Soul Modal
  function renderSoulThemeChips() {
    if (!soulThemeChips) return;
    soulThemeChips.innerHTML = "";
    THEMES.forEach((t, idx) => {
      const btn = document.createElement("button"); btn.type = "button";
      btn.className = `chip ${idx === themeIdx ? "on" : ""}`; btn.textContent = t.name;
      if (idx === themeIdx) { btn.style.borderColor = t.p; btn.style.color = t.p; }
      btn.addEventListener("click", () => { JarvisSfx.playHoloMorph(); themeIdx = idx; localStorage.setItem("omni_theme_idx", String(themeIdx)); applyTheme(); });
      soulThemeChips.appendChild(btn);
    });
  }

  function applyTheme() {
    const t = THEMES[themeIdx];
    document.documentElement.style.setProperty("--p", t.p);
    document.documentElement.style.setProperty("--s", t.s);
    document.documentElement.style.setProperty("--h", t.h);
    renderSoulThemeChips(); drawCircuitTraces();
  }

  async function openSoulModal() {
    JarvisSfx.playClickBlip(); pauseListeningForSystem(); renderSoulThemeChips();
    await fetchVoicesCatalog(); draftTtsModel = currentTtsModel; draftTtsVoice = currentTtsVoice;
    renderModelSelectOptions(); ttsModelSelect.value = draftTtsModel;
    voiceStatus.style.color = "var(--p)"; voiceStatus.textContent = `বর্তমান ভয়েস: ${currentTtsVoice}`;
    renderVoiceGrid(); soulOverlay.hidden = false;
  }
  if (nodeSoul) nodeSoul.addEventListener("click", openSoulModal);
  if (soulCloseBtn) soulCloseBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); stopSpeaking(); soulOverlay.hidden = true; scheduleMicRestart(240); });

  // Setting Modal
  async function openSettingModal() {
    JarvisSfx.playClickBlip(); pauseListeningForSystem();
    if (keyErr) keyErr.textContent = "";
    if (!isRemote) await loadRemoteInfo();
    settingOverlay.hidden = false;
  }
  function closeSettingModal() {
    JarvisSfx.playClickBlip(); settingOverlay.hidden = true; scheduleMicRestart(240);
  }
  if (nodeSetting) nodeSetting.addEventListener("click", openSettingModal);
  if (settingCloseBtn) settingCloseBtn.addEventListener("click", closeSettingModal);
  const openKeyModalBtn = document.getElementById("openKeyModalBtn");
  if (openKeyModalBtn) openKeyModalBtn.addEventListener("click", openSettingModal);
  const openVoiceModalBtn = document.getElementById("openVoiceModalBtn");
  if (openVoiceModalBtn) openVoiceModalBtn.addEventListener("click", () => openSoulModal());

  // ---- API KEY ACTIVATE (was missing entirely: the button did nothing!) ----
  async function saveApiKeyFromUi() {
    if (!keyInput || !keySave) return;
    const cleaned = (keyInput.value || "").trim().replace(/^["']|["']$/g, "").replace(/\s+/g, "");
    if (!cleaned) {
      if (keyErr) { keyErr.style.color = "var(--bad)"; keyErr.textContent = "আগে নতুন API key paste করুন, তারপর ACTIVATE চাপুন।"; }
      return;
    }
    const oldLabel = keySave.textContent;
    keySave.disabled = true; keySave.textContent = "CONNECTING…";
    if (keyErr) keyErr.textContent = "";
    try {
      await ensureToken();
      const res = await fetch("/api/key", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ key: cleaned }) });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.ok) {
        keyInput.value = "";
        if (keyErr) {
          keyErr.style.color = "var(--ok)";
          keyErr.textContent = data.validated === false
            ? "✅ Key সেভ হয়েছে (নেটওয়ার্কের কারণে এখন যাচাই হয়নি)। এখন কথা বলে দেখুন, Mubarak Sir!"
            : "✅ API key Google দিয়ে যাচাই করে connect হয়েছে! এখন কথা বলুন, Mubarak Sir।";
        }
        showToast("API key connect হয়েছে!");
        await unlockAudioEngine(); JarvisSfx.playUplinkConfirm();
        setTimeout(() => closeSettingModal(), 1400);
      } else {
        if (keyErr) { keyErr.style.color = "var(--bad)"; keyErr.textContent = data.error || "Key connect হয়নি — আবার চেষ্টা করুন।"; }
        JarvisSfx.playMicSleep();
      }
    } catch (_) {
      if (keyErr) { keyErr.style.color = "var(--bad)"; keyErr.textContent = "সার্ভারের সাথে যোগাযোগ হয়নি — OMNI PC server চলছে কিনা দেখুন।"; }
    } finally {
      keySave.disabled = false; keySave.textContent = oldLabel;
    }
  }
  if (keySave) keySave.addEventListener("click", saveApiKeyFromUi);
  if (keyInput) keyInput.addEventListener("keydown", (e) => { if (e.key === "Enter") { e.preventDefault(); saveApiKeyFromUi(); } });

  // Restart & Log Modals
  if (restartBtn) {
    restartBtn.addEventListener("click", () => {
      JarvisSfx.playMicWake(); stopSpeaking(); chat.innerHTML = ""; renderedKeys.length = 0;
      if (chatEmpty) chat.appendChild(chatEmpty);
      transcriptOmni.textContent = "Ready for Mubarak Sir..."; transcriptYou.textContent = "Tap Mic or START AI...";
      showToast("নতুন সেশন শুরু হয়েছে, Mubarak Sir!");
    });
  }
  if (logBtn) logBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); logOverlay.hidden = false; });
  if (logCloseBtn) logCloseBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); logOverlay.hidden = true; });
  if (clearLogBtn) clearLogBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); logContainer.innerHTML = ""; });

  // Live Camera & Share Screen (CRITICAL: SHARE SCREEN OPENS LIVE SCREEN SNAPSHOT PREVIEW MODAL)
  if (liveCameraBtn) {
    liveCameraBtn.addEventListener("click", async () => {
      JarvisSfx.playPortalOpen(); cameraOverlay.hidden = false;
      cameraStatus.style.color = "var(--p)"; cameraStatus.textContent = "লাইভ ক্যামেরা চালু হচ্ছে...";
      try {
        cameraStream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
        cameraVideo.srcObject = cameraStream;
        cameraStatus.style.color = "var(--ok)"; cameraStatus.textContent = "লাইভ ক্যামেরা চালু আছে।";
      } catch (_) {
        cameraStatus.style.color = "var(--bad)"; cameraStatus.textContent = "ক্যামেরা পাওয়া যায়নি বা অনুমতি দেওয়া হয়নি।";
      }
    });
  }
  if (cameraCloseBtn) {
    cameraCloseBtn.addEventListener("click", () => {
      JarvisSfx.playClickBlip(); cameraOverlay.hidden = true;
      if (cameraStream) { try { cameraStream.getTracks().forEach((t) => t.stop()); } catch (_) {} cameraStream = null; }
      cameraVideo.srcObject = null;
    });
  }

  let screenTimer = null;
  function loadScreenSharePreview() {
    screenShareOverlay.hidden = false;
    screenShareStatus.style.color = "var(--p)";
    screenShareStatus.textContent = "লাইভ স্ক্রিন লোড হচ্ছে...";
    clearTimeout(screenTimer);
    const next = () => {
      if (screenShareOverlay.hidden) return;
      screenShareImg.src = `/api/screen?token=${encodeURIComponent(token)}&t=${Date.now()}`;
    };
    screenShareImg.onload = () => { screenShareStatus.style.color = "var(--ok)"; screenShareStatus.textContent = "● LIVE"; screenTimer = setTimeout(next, 500); };
    screenShareImg.onerror = () => { screenShareStatus.style.color = "var(--bad)"; screenShareStatus.textContent = "স্ক্রিন ক্যাপচার করা যাচ্ছে না।"; screenTimer = setTimeout(next, 2000); };
    next();
  }

  async function toggleScreenShare() {
    await ensureToken();
    if (!isRemote) {
      try {
        const res = await fetch("/api/screen/float", { method: "POST", headers: getHeaders(true), body: "{}" });
        const d = await res.json();
        if (d.ok) {
          if (d.open) await requestWindowFloat(true);
          showToast(d.open ? "লাইভ স্ক্রিন ফ্লোটিং চালু হয়েছে" : "স্ক্রিন শেয়ার বন্ধ হয়েছে");
          return;
        }
      } catch (_) {}
    }
    loadScreenSharePreview();
  }

  if (shareScreenBtn) {
    shareScreenBtn.addEventListener("click", () => { JarvisSfx.playScanPulse(); JarvisSfx.playScanSweep(); toggleScreenShare(); });
  }
  if (screenShareCloseBtn) {
    screenShareCloseBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); screenShareOverlay.hidden = true; });
  }
  if (screenShareRefreshBtn) {
    screenShareRefreshBtn.addEventListener("click", () => { JarvisSfx.playScanPulse(); JarvisSfx.playScanSweep(); loadScreenSharePreview(); });
  }
  if (screenShareAskBtn) {
    screenShareAskBtn.addEventListener("click", () => {
      JarvisSfx.playClickBlip();
      screenShareOverlay.hidden = true;
      openChatModal();
      input.value = "আমার পিসির স্ক্রিনে এখন কী দেখা যাচ্ছে বলো।";
      composer.dispatchEvent(new Event("submit"));
    });
  }

  // ---- FLOATING WINDOW & DRAG (DESKTOP PC) ----
  function applyFloatUiState(enabled, topmost = null) {
    if (isRemote) return;
    const changed = isFloatMode !== Boolean(enabled);
    isFloatMode = Boolean(enabled);
    phoneEl.classList.toggle("float-mode", isFloatMode);
    if (topmost !== null) { isPinnedTopmost = Boolean(topmost); floatPinBtn.classList.toggle("on", isPinnedTopmost); }
    if (changed) JarvisSfx.playHoloMorph();
    setTimeout(resizeOrb, 60);
  }

  async function requestWindowFloat(enabled) {
    if (isRemote) return;
    try {
      const res = await fetch("/api/window/float", {
        method: "POST", headers: getHeaders(true), body: JSON.stringify({ enabled, width: 350, height: 470 })
      });
      if (res.ok) applyFloatUiState(enabled, enabled);
    } catch (_) {}
  }

  if (floatBtn) floatBtn.addEventListener("click", () => requestWindowFloat(true));
  if (expandBtn) expandBtn.addEventListener("click", () => requestWindowFloat(false));
  if (floatPinBtn) {
    floatPinBtn.addEventListener("click", async () => {
      if (isRemote) return;
      isPinnedTopmost = !isPinnedTopmost; floatPinBtn.classList.toggle("on", isPinnedTopmost);
      JarvisSfx.playClickBlip();
      try {
        await fetch("/api/window/pin", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ enabled: isPinnedTopmost }) });
      } catch (_) {}
      showToast(isPinnedTopmost ? "উইন্ডো সবসময় উপরে পিন করা হয়েছে 📌" : "পিন খোলা হয়েছে");
    });
  }

  if (floatDragHandle) {
    let dragging = false; let startScreenX = 0; let startScreenY = 0; let winStartX = 0; let winStartY = 0; let moveRaf = null;
    floatDragHandle.addEventListener("pointerdown", async (e) => {
      if (isRemote || e.button !== 0) return;
      dragging = true; startScreenX = e.screenX; startScreenY = e.screenY;
      const dpr = window.devicePixelRatio || 1;
      winStartX = Math.round(window.screenX * dpr); winStartY = Math.round(window.screenY * dpr);
      try { floatDragHandle.setPointerCapture(e.pointerId); } catch (_) {}
      try {
        const res = await fetch("/api/window/pos", { headers: getHeaders(false) });
        if (res.ok) { const d = await res.json(); if (d.ok) { winStartX = d.x; winStartY = d.y; } }
      } catch (_) {}
    });
    floatDragHandle.addEventListener("pointermove", (e) => {
      if (!dragging) return;
      const dpr = window.devicePixelRatio || 1;
      const pX = Math.round(winStartX + (e.screenX - startScreenX) * dpr);
      const pY = Math.round(winStartY + (e.screenY - startScreenY) * dpr);
      if (!moveRaf) {
        moveRaf = requestAnimationFrame(() => {
          moveRaf = null; if (!dragging) return;
          fetch("/api/window/move", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ x: pX, y: pY }) }).catch(() => {});
        });
      }
    });
    const endDrag = () => { dragging = false; };
    floatDragHandle.addEventListener("pointerup", endDrag);
    floatDragHandle.addEventListener("pointercancel", endDrag);
  }

  // ---- REMOTE CONTROL INFO & PAIRING ----
  function renderRemoteInfo(info) {
    if (!info || isRemote) return;
    remotePinText.textContent = info.pin || "------";
    remoteUrlText.value = info.active_url || info.lan_url || "";
    remoteLanInfo.textContent = `Same Wi-Fi URL: ${info.lan_url || "—"}`;
    remoteSessionsText.textContent = `Connected phones: ${info.sessions || 0}`;
    remoteQrImg.src = `/api/remote/qr?token=${encodeURIComponent(token)}&t=${Date.now()}`;

    currentTunnelStatus = info.tunnel_status || "OFF";
    if (currentTunnelStatus === "ONLINE") {
      tunnelStatusText.style.color = "var(--ok)";
      tunnelStatusText.textContent = `ONLINE (HTTPS): ${info.public_url} — এই লিংকটা ফোনে খুলুন, 6-digit code দিন, তারপর কথা বলুন ও PC control করুন!`;
      toggleTunnelBtn.textContent = "🛑 STOP OUTSIDE LINK"; toggleTunnelBtn.disabled = false;
    } else if (currentTunnelStatus === "DOWNLOADING") {
      tunnelStatusText.style.color = "var(--p)"; tunnelStatusText.textContent = "Cloudflare Tunnel ডাউনলোড হচ্ছে (~30MB)... অপেক্ষা করুন।";
      toggleTunnelBtn.textContent = "⏳ DOWNLOADING..."; toggleTunnelBtn.disabled = true;
    } else if (currentTunnelStatus === "STARTING") {
      tunnelStatusText.style.color = "var(--warn)"; tunnelStatusText.textContent = "সুরক্ষিত HTTPS লিংক চালু হচ্ছে... লিংকটা এখানেই দেখাবে।";
      toggleTunnelBtn.textContent = "⏳ STARTING..."; toggleTunnelBtn.disabled = true;
    } else if (currentTunnelStatus === "ERROR") {
      tunnelStatusText.style.color = "var(--bad)"; tunnelStatusText.textContent = info.tunnel_error || "টানেল চালু করা যায়নি।";
      toggleTunnelBtn.textContent = "🌐 RETRY OUTSIDE LINK (HTTPS)"; toggleTunnelBtn.disabled = false;
    } else {
      tunnelStatusText.style.color = "var(--t2)"; tunnelStatusText.textContent = "লোকাল Wi-Fi তে সংযুক্ত। বাইরে (Mobile Data) থেকে চালাতে নিচের বাটন চাপুন:";
      toggleTunnelBtn.textContent = "🌐 ENABLE OUTSIDE LINK (HTTPS)"; toggleTunnelBtn.disabled = false;
    }
  }

  async function loadRemoteInfo() {
    if (isRemote) return;
    try { const res = await fetch("/api/remote/info", { headers: getHeaders(false) }); if (res.ok) renderRemoteInfo(await res.json()); } catch (_) {}
  }

  if (refreshPinBtn) {
    refreshPinBtn.addEventListener("click", async () => {
      JarvisSfx.playClickBlip();
      try {
        const res = await fetch("/api/remote/refresh-pin", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ revoke: false }) });
        if (res.ok) { renderRemoteInfo(await res.json()); showToast("নতুন ৬ সংখ্যার কোড তৈরি হয়েছে!"); }
      } catch (_) {}
    });
  }
  if (copyRemoteUrlBtn) {
    copyRemoteUrlBtn.addEventListener("click", async () => {
      JarvisSfx.playUplinkConfirm();
      try { await navigator.clipboard.writeText(remoteUrlText.value); showToast("রিমোট URL কপি হয়েছে!"); }
      catch (_) { remoteUrlText.select(); document.execCommand("copy"); showToast("রিমোট URL কপি হয়েছে!"); }
    });
  }
  if (toggleTunnelBtn) {
    toggleTunnelBtn.addEventListener("click", async () => {
      JarvisSfx.playPortalOpen();
      const act = currentTunnelStatus === "ONLINE" ? "stop" : "start";
      try {
        const res = await fetch("/api/remote/tunnel", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ action: act }) });
        if (res.ok) renderRemoteInfo(await res.json());
      } catch (_) {}
    });
  }

  async function pairWithPin(pin) {
    const clean = String(pin || "").replace(/\D+/g, "").slice(0, 6);
    if (clean.length !== 6) { pinLoginErr.textContent = "৬ সংখ্যার সঠিক কোড লিখুন।"; return false; }
    pinLoginErr.style.color = "var(--p)"; pinLoginErr.textContent = "পিসির সাথে সংযোগ হচ্ছে...";
    try {
      const res = await fetch("/api/remote/pair", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ pin: clean }) });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.ok && data.token) {
        token = data.token; localStorage.setItem("omni_remote_token", token);
        pinOverlay.hidden = true; pinLoginErr.textContent = "";
        await unlockAudioEngine(); JarvisSfx.playUplinkConfirm();
        showToast("পিসির সাথে সফলভাবে কানেক্ট হয়েছে!"); return true;
      }
      pinLoginErr.style.color = "var(--bad)"; pinLoginErr.textContent = data.error || "কোডটি সঠিক নয়।"; return false;
    } catch (_) {
      pinLoginErr.style.color = "var(--bad)"; pinLoginErr.textContent = "পিসির সার্ভারের সাথে সংযোগ পাওয়া যাচ্ছে না।"; return false;
    }
  }

  if (pinLoginBtn) {
    pinLoginBtn.addEventListener("click", async () => {
      await unlockAudioEngine();
      if (await pairWithPin(pinLoginInput.value)) { await loadState(); await fetchVoicesCatalog(); connectStream(); }
    });
  }
  if (pinLoginInput) {
    pinLoginInput.addEventListener("keydown", (e) => { if (e.key === "Enter") { e.preventDefault(); pinLoginBtn.click(); } });
  }

  // ---- BARGE-IN MONITOR ----
  async function startBargeInMonitor() {
    // On phone (remote) clients the SpeechRecognition mic must have the device
    // to itself — a second getUserMedia stream can silence it on Android Chrome.
    if (isRemote) return;
    if (bargeStream || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) return;
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
      if (!continuousMicMode) { stream.getTracks().forEach((t) => t.stop()); return; }
      bargeStream = stream;
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      bargeCtx = new AudioCtx();
      const source = bargeCtx.createMediaStreamSource(stream);
      bargeAnalyser = bargeCtx.createAnalyser();
      bargeAnalyser.fftSize = 512;
      source.connect(bargeAnalyser);
      bargeData = new Uint8Array(bargeAnalyser.fftSize);
      bargeLoudSince = 0;

      const tick = () => {
        if (!continuousMicMode || !bargeAnalyser) { bargeRaf = null; return; }
        const now = performance.now();
        const canInterrupt = (isSpeakingAudio || isBusy) && settingOverlay.hidden && soulOverlay.hidden && memoryOverlay.hidden && logOverlay.hidden && cameraOverlay.hidden && pinOverlay.hidden && (now - speakingStartedAt > 450) && (now - lastBargeTriggerAt > 1200);
        if (canInterrupt) {
          bargeAnalyser.getByteTimeDomainData(bargeData);
          let sumSq = 0;
          for (let i = 0; i < bargeData.length; i++) {
            const norm = (bargeData[i] - 128) / 128; sumSq += norm * norm;
          }
          const rms = Math.sqrt(sumSq / bargeData.length);
          if (rms > 0.085) {
            if (!bargeLoudSince) bargeLoudSince = now;
            if (now - bargeLoudSince >= 150) { bargeLoudSince = 0; lastBargeTriggerAt = now; triggerBargeInInterrupt(); }
          } else { bargeLoudSince = 0; }
        } else { bargeLoudSince = 0; }
        bargeRaf = requestAnimationFrame(tick);
      };
      bargeRaf = requestAnimationFrame(tick);
    } catch (_) {}
  }

  function stopBargeInMonitor() {
    if (bargeRaf) { cancelAnimationFrame(bargeRaf); bargeRaf = null; }
    if (bargeCtx) { try { bargeCtx.close(); } catch (_) {} bargeCtx = null; }
    bargeAnalyser = null; bargeData = null; bargeLoudSince = 0;
    if (bargeStream) { try { bargeStream.getTracks().forEach((t) => t.stop()); } catch (_) {} bargeStream = null; }
  }

  function triggerBargeInInterrupt() {
    // Sir is speaking over OMNI: cut the voice at once and LISTEN to his actual
    // words — the server classifies them (থামো = stop now / new command = replace /
    // এটাও করো = queue / answer = continue). A loud noise alone must NOT kill
    // the running task, and his words must never be thrown away.
    stopSpeaking(); JarvisSfx.playMicWake();
    pill.className = "pill LISTENING"; pillText.textContent = "Listening...";
    updateMicUi(); scheduleMicRestart(80);
  }

  // ---- CONTINUOUS MIC UI & HELPERS ----
  function updateMicUi() {
    if (!continuousMicMode) {
      mic.classList.remove("on", "standby"); mic.setAttribute("aria-pressed", "false");
      startAiBtn.classList.remove("active"); startAiLabel.textContent = "START AI";
    } else if (isListening) {
      mic.classList.add("on"); mic.classList.remove("standby"); mic.setAttribute("aria-pressed", "true");
      startAiBtn.classList.add("active"); startAiLabel.textContent = "STOP AI";
    } else {
      mic.classList.remove("on"); mic.classList.add("standby"); mic.setAttribute("aria-pressed", "true");
      startAiBtn.classList.add("active"); startAiLabel.textContent = "STOP AI";
    }
  }

  function clearMicRestart() { if (micRestartTimer) { clearTimeout(micRestartTimer); micRestartTimer = null; } }

  function pauseListeningForSystem() {
    clearMicRestart();
    clearTimeout(speechTimer); speechText = ""; sessionFinalText = "";
    if (recognition && isListening) { try { recognition.abort(); } catch (_) {} isListening = false; }
    updateMicUi();
  }

  function canResumeListening() {
    // Mic stays available WHILE a task runs (and while the approval prompt,
    // blueprint or screen-share view is open) so Sir can STEER mid-task by
    // voice: থামো / এটা ছেড়ে ওটা করো / এটাও করো / উত্তর. It only yields while
    // OMNI's own voice is playing (isSpeakingAudio) or a settings modal is open.
    return continuousMicMode && recognition && !isListening && !isSpeakingAudio && settingOverlay.hidden && soulOverlay.hidden && memoryOverlay.hidden && logOverlay.hidden && cameraOverlay.hidden && pinOverlay.hidden;
  }

  function startListeningOnce() {
    if (!canResumeListening()) { updateMicUi(); return; }
    try { recognition.lang = voiceLang; recognition.start(); } catch (_) { scheduleMicRestart(300); }
  }

  function scheduleMicRestart(delayMs = 200) {
    clearMicRestart();
    if (!continuousMicMode || !recognition) return;
    micRestartTimer = setTimeout(() => { micRestartTimer = null; startListeningOnce(); }, delayMs);
  }

  // ---- MUTE BUTTON ----
  function updateMuteUi() {
    if (voiceMuteBtn) {
      voiceMuteBtn.textContent = isVoiceMuted ? "🔇" : "🔊";
      voiceMuteBtn.style.opacity = isVoiceMuted ? "0.55" : "1";
    }
  }

  if (voiceMuteBtn) {
    voiceMuteBtn.addEventListener("click", async () => {
      isVoiceMuted = !isVoiceMuted; localStorage.setItem("omni_voice_muted", isVoiceMuted ? "1" : "0");
      updateMuteUi();
      if (isVoiceMuted) { stopSpeaking(); showToast("ভয়েস ও সাউন্ড মিউট করা হয়েছে।"); scheduleMicRestart(200); }
      else { await unlockAudioEngine(); JarvisSfx.playUplinkConfirm(); showToast(`Google AI Studio ভয়েস চালু (${currentTtsVoice})।`); }
    });
  }
  updateMuteUi();

  // ---- AUDIO STOP & CLEANUP ----
  function stopSpeaking(clearQueue = true) {
    if (clearQueue) { speechQueue.length = 0; speechQueueBusy = false; }
    isSpeakingAudio = false; window.__omniSpeaking = false;
    if (activeTtsAbort) { try { activeTtsAbort.abort(); } catch (_) {} activeTtsAbort = null; }
    if (activeAudioSource) { try { activeAudioSource.onended = null; activeAudioSource.stop(); activeAudioSource.disconnect(); } catch (_) {} activeAudioSource = null; }
    if (activeHtmlAudio) { try { activeHtmlAudio.pause(); activeHtmlAudio.currentTime = 0; activeHtmlAudio.src = ""; } catch (_) {} activeHtmlAudio = null; }
    if (activeHtmlAudioUrl) { try { URL.revokeObjectURL(activeHtmlAudioUrl); } catch (_) {} activeHtmlAudioUrl = null; }
  }

  function cleanTextForSpeech(raw) {
    return String(raw || "").replace(/[*_#`~]+/g, " ").replace(/https?:\/\/\S+/g, "").replace(/\s+/g, " ").trim();
  }

  // Tap the playing voice into an analyser so avatar lip-sync follows the real audio.
  function connectLipSyncAnalyser(ctx, src) {
    try {
      ttsAnalyser = ctx.createAnalyser();
      ttsAnalyser.fftSize = 512;
      ttsAnalyserData = new Uint8Array(ttsAnalyser.fftSize);
      src.connect(ttsAnalyser);
      ttsAnalyser.connect(sharedCompressor || ctx.destination);
    } catch (_) {
      try { src.connect(ctx.destination); } catch (_) {}
    }
  }

  // Fast human playback: a media element routed through WebAudio at
  // playbackRate 1.25 with preservesPitch — quicker speech, no chipmunk
  // pitch shift, no decode stalls mid-sentence; lip-sync still taps it.
  function playSpeechBytes(arrBuf, onEnded) {
    const blobUrl = URL.createObjectURL(new Blob([arrBuf], { type: "audio/wav" }));
    activeHtmlAudioUrl = blobUrl;
    const a = new Audio(blobUrl);
    activeHtmlAudio = a;
    a.volume = 1.0;
    try { a.playbackRate = 1.25; a.preservesPitch = true; } catch (_) {}
    a.onended = onEnded;
    a.onerror = onEnded;
    const ctx = getOrCreateAudioCtx(false);
    if (ctx && ctx.state === "running") {
      try {
        const src = ctx.createMediaElementSource(a);
        connectLipSyncAnalyser(ctx, src);
        activeAudioSource = src;
        a.play().catch(() => { try { src.disconnect(); } catch (_) {} });
        return;
      } catch (_) { /* plain element fallback below */ }
    }
    a.play().catch(onEnded);
  }

  // Real-time voice lines (step announcements, then the final reply) play
  // through this FIFO queue — one finishes before the next starts, so a
  // sentence is never cut off by the following one.
  function playQueuedSpeech(audioId) {
    speechQueueBusy = true;
    playCachedAudio(audioId, null, null, () => {
      speechQueueBusy = false;
      const next = speechQueue.shift();
      if (next) playQueuedSpeech(next);
      else if (pendingStartupSpeechText) unlockAudioEngine();
    });
  }
  function enqueueSpeech(audioId) {
    if (!audioId) return;
    if (speechQueueBusy || isSpeakingAudio || speechQueue.length) speechQueue.push(audioId);
    else playQueuedSpeech(audioId);
  }

  async function playCachedAudio(audioId, onReadyToShow = null, statusLabel = null, onEnded = null) {
    let shown = false;
    const showOnce = () => { if (!shown) { shown = true; if (onReadyToShow) onReadyToShow(); } };
    let endedFired = false;
    const fireEnd = () => { if (!endedFired) { endedFired = true; if (onEnded) { try { onEnded(); } catch (_) {} } } };
    if (!audioId || isVoiceMuted) { showOnce(); scheduleMicRestart(200); fireEnd(); return; }
    if (playedAudioIds.has(audioId)) { showOnce(); fireEnd(); return; }
    playedAudioIds.add(audioId);
    if (playedAudioIds.size > 40) { const first = playedAudioIds.values().next().value; playedAudioIds.delete(first); }

    stopSpeaking(false); isSpeakingAudio = true; window.__omniSpeaking = true; speakingStartedAt = performance.now(); pauseListeningForSystem();
    const url = `/api/audio/${encodeURIComponent(audioId)}?token=${encodeURIComponent(token)}`;
    const controller = new AbortController(); activeTtsAbort = controller;

    const finish = () => {
      clearTimeout(showTimer); showOnce();
      if (activeAudioSource) { try { activeAudioSource.stop(); } catch (_) {} activeAudioSource = null; }
      isSpeakingAudio = false; window.__omniSpeaking = false;
      if (!isListening && !isBusy) { pill.className = "pill WAKE"; pillText.textContent = "Standby"; }
      scheduleMicRestart(200);
      fireEnd();
    };

    const showTimer = setTimeout(showOnce, 280);

    try {
      const res = await fetch(url, { signal: controller.signal });
      if (!res.ok) throw new Error("Audio fetch failed");
      const arrBuf = await res.arrayBuffer();
      if (controller.signal.aborted) { fireEnd(); return; }

      const ctx = getOrCreateAudioCtx(false);
      if (ctx && ctx.state === "suspended") { try { await ctx.resume(); } catch (_) {} }
      speakingStartedAt = performance.now();
      JarvisSfx.playVoiceComm();
      showOnce();
      pill.className = "pill SPEAKING"; pillText.textContent = statusLabel || `Speaking (${currentTtsVoice})`;
      playSpeechBytes(arrBuf, finish);
    } catch (_) { finish(); }
    finally { if (activeTtsAbort === controller) activeTtsAbort = null; }
  }

  // ---- VOICE CATALOG & PREVIEW ----
  async function previewGoogleAiStudioVoice(rawText, modelToUse, voiceToUse) {
    const text = cleanTextForSpeech(rawText);
    if (!text) return;
    stopSpeaking(); isSpeakingAudio = true; window.__omniSpeaking = true; speakingStartedAt = performance.now(); pauseListeningForSystem();
    const voiceMeta = allVoices.find((v) => v.name === voiceToUse);
    const styleHint = voiceMeta ? `warm, natural, human, ${voiceMeta.style}` : "warm, natural, human, clear";
    const controller = new AbortController(); activeTtsAbort = controller;
    if (voiceStatus) { voiceStatus.style.color = "var(--p)"; voiceStatus.textContent = `অডিও তৈরি হচ্ছে (${voiceToUse})...`; }

    try {
      await ensureToken();
      const res = await fetch("/api/tts", {
        method: "POST", headers: getHeaders(true),
        body: JSON.stringify({ text, model: modelToUse, voice: voiceToUse, style: styleHint }),
        signal: controller.signal
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const arrBuf = await res.arrayBuffer();
      if (controller.signal.aborted) return;
      const c = getOrCreateAudioCtx(true);
      if (c && c.state === "running") {
        const decoded = await c.decodeAudioData(arrBuf);
        const src = c.createBufferSource(); src.buffer = decoded; connectLipSyncAnalyser(c, src);
        activeAudioSource = src; JarvisSfx.playVoiceComm();
        if (voiceStatus) { voiceStatus.style.color = "var(--ok)"; voiceStatus.textContent = `চলছে: ${voiceToUse}`; }
        src.onended = () => { isSpeakingAudio = false; window.__omniSpeaking = false; activeAudioSource = null; if (voiceStatus) { voiceStatus.style.color = "var(--p)"; voiceStatus.textContent = "প্রিভিউ শেষ — SAVE VOICE চাপুন।"; } };
        src.start(0);
      }
    } catch (_) {
      isSpeakingAudio = false; window.__omniSpeaking = false;
      if (voiceStatus) { voiceStatus.style.color = "var(--bad)"; voiceStatus.textContent = "প্রিভিউ পাওয়া যায়নি — অন্য একটি TTS মডেল বেছে নিন (API key/কোটা দেখুন)।"; }
    } finally { if (activeTtsAbort === controller) activeTtsAbort = null; }
  }

  function renderModelSelectOptions() {
    if (!allModels.length || !ttsModelSelect) return;
    ttsModelSelect.innerHTML = "";
    allModels.forEach((m) => {
      const opt = document.createElement("option"); opt.value = m.id; opt.textContent = `${m.label} — ${m.desc}`;
      ttsModelSelect.appendChild(opt);
    });
    if (allModels.some((m) => m.id === draftTtsModel)) ttsModelSelect.value = draftTtsModel;
  }

  async function fetchVoicesCatalog() {
    if (!token) return;
    try {
      const res = await fetch("/api/voices", { headers: getHeaders(false) });
      if (!res.ok) return;
      const data = await res.json();
      if (Array.isArray(data.models)) allModels = data.models;
      if (Array.isArray(data.voices)) allVoices = data.voices;
      if (data.model) currentTtsModel = data.model;
      if (data.voice) { currentTtsVoice = data.voice; if (voiceBadge) voiceBadge.textContent = `🎙️ ${currentTtsVoice}`; }
      renderModelSelectOptions();
    } catch (_) {}
  }

  function renderVoiceGrid() {
    if (!voiceGrid) return;
    voiceGrid.innerHTML = "";
    const filtered = allVoices.filter((v) => voiceFilter === "ALL" || v.gender === voiceFilter);
    filtered.forEach((v) => {
      const card = document.createElement("button"); card.type = "button";
      const isSelected = v.name === draftTtsVoice;
      card.style.cssText = `text-align: left; padding: 10px 12px; border-radius: 10px; background: ${isSelected ? "rgba(0,229,255,0.14)" : "var(--elev)"}; border: 1px solid ${isSelected ? "var(--p)" : "var(--line)"}; display: flex; flex-direction: column; gap: 3px; cursor: pointer;`;
      card.innerHTML = `<div style="display:flex;justify-content:space-between;align-items:center;gap:6px;"><b style="font-family:Orbitron,sans-serif;font-size:12px;color:${isSelected ? "var(--p)" : "var(--t1)"};">${escapeHtml(v.name)}</b><span style="font-family:'JetBrains Mono',monospace;font-size:9px;padding:2px 6px;border-radius:999px;border:1px solid var(--line);color:${v.gender === "Female" ? "#A8F9FF" : "#00E676"};">${escapeHtml(v.gender)}</span></div><small style="font-size:11px;color:var(--t2);line-height:1.25;">${escapeHtml(v.style)}</small>`;
      card.addEventListener("click", () => { JarvisSfx.playClickBlip(); draftTtsVoice = v.name; syncAvatarToVoiceGender(v.name); renderVoiceGrid(); if (voiceStatus) { voiceStatus.style.color = "var(--p)"; voiceStatus.textContent = `নির্বাচিত: ${v.name} (${v.gender})`; } });
      voiceGrid.appendChild(card);
    });
  }

  if (soulCloseBtn) soulCloseBtn.addEventListener("click", () => { JarvisSfx.playClickBlip(); stopSpeaking(); soulOverlay.hidden = true; scheduleMicRestart(240); });
  document.querySelectorAll("[data-vfilter]").forEach((chip) => {
    chip.addEventListener("click", () => {
      voiceFilter = chip.dataset.vfilter;
      document.querySelectorAll("[data-vfilter]").forEach((c) => c.classList.toggle("on", c === chip));
      JarvisSfx.playClickBlip(); renderVoiceGrid();
    });
  });
  function personaGenderForVoice(name) {
    const v = (allVoices || []).find((x) => x.name === name);
    return v ? String(v.gender || "").toLowerCase() : "";
  }
  function syncAvatarToPersona(gender) {
    if (!gender) return;
    currentPersonaGender = gender;
    if (!avatarChips || gender === "orb") return;  // orb: first chip listener already swapped the picture
    const av = gender === "female" ? "aria.jpg" : gender === "male" ? "archer.jpg" : "";
    if (!av) return;
    avatarChips.querySelectorAll("button").forEach((b) => b.classList.toggle("on", b.dataset.av === av));
    try { localStorage.setItem("omni_avatar", av); } catch (_) {}
    applyAvatarSelection(av);
  }
  function syncAvatarToVoiceGender(voiceName) {
    // In Orb mode the voice is Sir's designated one — a voice event must NOT
    // drag the avatar back to Female/Male (that made Orb unreachable).
    if (currentPersonaGender === "orb") return;
    syncAvatarToPersona(personaGenderForVoice(voiceName));
  }

  document.querySelectorAll(".av-chip[data-av]").forEach((chip) => {
    chip.addEventListener("click", async () => {
      const av = chip.dataset.av;
      const gender = av === "aria.jpg" ? "female" : av === "archer.jpg" ? "male" : "orb";
      currentPersonaGender = gender;
      try {
        const res = await fetch("/api/persona", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ gender }) });
        if (!res.ok) return;
        const data = await res.json().catch(() => ({}));
        if (data.voice) { currentTtsVoice = data.voice; if (voiceBadge) voiceBadge.textContent = `🎙️ ${data.voice}`; }
        showToast(gender === "female" ? `Female avatar + voice lock চালু (${data.voice || "Aoede"})` : gender === "male" ? `Male avatar + voice lock চালু (${data.voice || "Fenrir"})` : "Orb mode — designated voice থাকবে");
      } catch (_) {}
    });
  });
  if (voicePreviewBtn) voicePreviewBtn.addEventListener("click", () => { previewGoogleAiStudioVoice(`নমস্কার Mubarak Sir! আমি ${draftTtsVoice} বলছি।`, draftTtsModel, draftTtsVoice); });
  if (voiceSave) {
    voiceSave.addEventListener("click", async () => {
      if (voiceStatus) { voiceStatus.style.color = "var(--p)"; voiceStatus.textContent = "সেভ হচ্ছে..."; }
      try {
        await ensureToken();
        const res = await fetch("/api/voice", {
          method: "POST", headers: getHeaders(true), body: JSON.stringify({ model: ttsModelSelect.value, voice: draftTtsVoice })
        });
        const data = await res.json().catch(() => ({}));
        if (res.ok && data.ok) {
          currentTtsModel = data.model || ttsModelSelect.value;
          currentTtsVoice = data.voice || draftTtsVoice;
          if (data.persona_gender) currentPersonaGender = data.persona_gender;
          if (voiceBadge) voiceBadge.textContent = `🎙️ ${currentTtsVoice}`;
          syncAvatarToVoiceGender(currentTtsVoice);
          JarvisSfx.playUplinkConfirm(); soulOverlay.hidden = true; showToast(`ভয়েস সেভ হয়েছে: ${currentTtsVoice}`); scheduleMicRestart(240);
        } else { if (voiceStatus) { voiceStatus.style.color = "var(--bad)"; voiceStatus.textContent = data.error || "সেভ হয়নি।"; } }
      } catch (_) { if (voiceStatus) { voiceStatus.style.color = "var(--bad)"; voiceStatus.textContent = "সার্ভার সংযোগ বিচ্ছিন্ন।"; } }
    });
  }

  // ---- TOAST & TOKEN ----
  let toastTimer = null;
  function showToast(msg) {
    if (toastTimer) clearTimeout(toastTimer);
    toast.textContent = String(msg).slice(0, 120); toast.hidden = false;
    toastTimer = setTimeout(() => { toast.hidden = true; }, 3000);
  }

  async function ensureToken() {
    if (token || isRemote) return token;
    try {
      const res = await fetch("/api/token");
      if (res.ok) { const d = await res.json(); if (d.token) { token = d.token; window.__OMNI_TOKEN__ = token; } }
    } catch (_) {}
    return token;
  }

  // ---- GUARDIAN APPROVAL ----
  function showApproval(payload) {
    if (!payload) return;
    pauseListeningForSystem();
    currentApprovalId = payload.id;
    approveText.textContent = payload.reason || "এই কাজটির জন্য আপনার অনুমতি প্রয়োজন।";
    JarvisSfx.playGuardianAlert();
    const showPopup = () => { approveOverlay.hidden = false; };
    if (payload.audio_id && !isVoiceMuted) playCachedAudio(payload.audio_id, showPopup, "Asking Permission...");
    else showPopup();
  }

  async function resolveApproval(ok) {
    if (!currentApprovalId) return;
    stopSpeaking();
    if (ok) JarvisSfx.playUplinkConfirm();
    else JarvisSfx.playMicSleep();
    approveOverlay.hidden = true;
    const aid = currentApprovalId;
    currentApprovalId = null;
    try {
      await fetch("/api/approve", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ id: aid, ok }) });
    } catch (_) {}
  }
  allowBtn.addEventListener("click", () => resolveApproval(true));
  denyBtn.addEventListener("click", () => resolveApproval(false));

  // ---- CHAT & TRANSCRIPT ----
  function updateTranscriptBox(role, text) {
    if (role === "user") transcriptYou.textContent = text;
    else transcriptOmni.textContent = text;
  }

  function appendChat(role, text, timeStr) {
    const clean = String(text || "").trim();
    if (!clean) return false;
    const msgKey = `${role}|${clean}`;
    const now = Date.now();
    if (renderedKeys.some((item) => item.key === msgKey && (now - item.at) < 6000)) return false;

    renderedKeys.push({ key: msgKey, at: now });
    if (renderedKeys.length > 80) renderedKeys.shift();

    updateTranscriptBox(role, clean);
    if (chatEmpty && chatEmpty.parentElement) chatEmpty.remove();
    const div = document.createElement("div");
    div.className = `msg ${role}`;
    div.innerHTML = `<div>${escapeHtml(clean)}</div><time>${timeStr || new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}</time>`;
    chat.appendChild(div);
    chat.scrollTop = chat.scrollHeight;
    return true;
  }

  function escapeHtml(str) {
    return String(str).replace(/[&<>'"]/g, (tag) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", "'": "&#39;", "\"": "&quot;"
    }[tag] || tag));
  }

  // Jarvis-style live clock: Bangla daypart + time + date, ticking every second.
  const BN_MONTHS_JS = ["জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"];
  function bnDigits(s) { return String(s).replace(/[0-9]/g, (d) => "০১২৩৪৫৬৭৮৯"[Number(d)]); }
  function bnDaypart(h) { return h >= 5 && h < 12 ? "সকাল" : h >= 12 && h < 17 ? "দুপুর" : h >= 17 && h < 21 ? "বিকাল" : "রাত"; }
  function updateHudClock() {
    const el = document.getElementById("hudClock");
    if (!el) return;
    const now = new Date();
    const h12 = now.getHours() % 12 || 12;
    el.textContent = `${bnDaypart(now.getHours())} ${bnDigits(h12)}:${bnDigits(String(now.getMinutes()).padStart(2, "0"))}:${bnDigits(String(now.getSeconds()).padStart(2, "0"))} • ${bnDigits(now.getDate())} ${BN_MONTHS_JS[now.getMonth()]} ${bnDigits(now.getFullYear())}`;
  }
  updateHudClock();
  setInterval(updateHudClock, 1000);


  composer.addEventListener("submit", async (e) => {
    e.preventDefault();
    stopSpeaking();
    const text = input.value.trim();
    if (!text) return;
    input.value = "";
    JarvisSfx.playScanPulse();
    appendChat("user", text);
    // While a task is running, Sir's words STEER it (stop / replace / queue /
    // answer) — never reject them as "busy". The server classifies instantly.
    const wasBusy = isBusy;
    if (wasBusy) {
      pill.className = "pill THINKING"; pillText.textContent = "শুনেছি Sir…";
      transcriptOmni.textContent = "শুনেছি Sir।";
    } else {
      // Instant acknowledgement on screen — no waiting for the server round-trip.
      pill.className = "pill THINKING"; pillText.textContent = "শুনেছি Sir…";
      transcriptOmni.textContent = "শুনেছি Sir।";
      isBusy = true; pauseListeningForSystem();
    }

    try {
      await ensureToken();
      const res = await fetch("/api/command", {
        method: "POST", headers: getHeaders(true), body: JSON.stringify({ text, mode: currentMode })
      });
      const data = await res.json().catch(() => ({}));
      if (res.status === 401) {
        isBusy = false;
        if (isRemote) { localStorage.removeItem("omni_remote_token"); token = ""; pinOverlay.hidden = false; }
        else { token = ""; await ensureToken(); showToast("সেশন রিনিউ হয়েছে।"); scheduleMicRestart(250); }
      } else if (data.action === "started") {
        if (floatLive) floatLive.textContent = "▶ " + text;
      } else if (data.action === "stopped") {
        isBusy = false; stopBtn.hidden = true; sendBtn.hidden = false;
      } else if (data.action === "replacing") {
      } else if (data.action === "queued") {
      } else if (data.action === "answered") {
      } else if (data.action === "noted") {
        pillText.textContent = "শুনেছি Sir…";
      } else if (wasBusy) {
      }
      if (!data.ok && !wasBusy) { isBusy = false; scheduleMicRestart(250); }
      // Keep the mic available for the next mid-task instruction/answer.
      if (continuousMicMode && !isSpeakingAudio) scheduleMicRestart(900);
    } catch (_) {
      if (!wasBusy) { isBusy = false; scheduleMicRestart(250); }
      appendChat("omni", "সার্ভার সংযোগ বিচ্ছিন্ন।"); scheduleMicRestart(500);
    }
  });

  stopBtn.addEventListener("click", async () => {
    try { stopSpeaking(); } catch (_) {}
    try { JarvisSfx.playMicSleep(); } catch (_) {}
    try { await fetch("/api/stop", { method: "POST", headers: getHeaders(true) }); } catch (_) {}
  });

  // ---- SPEECH RECOGNITION (MIC) ----
  // Live interim text appears word-by-word; a final result commits almost
  // immediately (250ms), interim-only speech after a short 700ms pause.
  const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
  function commitSpeech() {
    clearTimeout(speechTimer);
    if (!continuousMicMode) { speechText = ""; sessionFinalText = ""; return; }
    if (suppressNextCommit) {
      // Intentional stop/pause: drop whatever was half-heard, never send it.
      suppressNextCommit = false;
      speechText = ""; sessionFinalText = "";
      return;
    }
    const text = speechText.trim(); speechText = ""; sessionFinalText = "";
    if (!text) return;
    try { recognition.abort(); } catch (_) {}
    input.value = text; composer.dispatchEvent(new Event("submit"));
  }
  if (SpeechRec) {
    recognition = new SpeechRec(); recognition.continuous = true; recognition.interimResults = true; recognition.lang = voiceLang;

    recognition.onstart = () => { isListening = true; speechText = ""; sessionFinalText = ""; updateMicUi(); pill.className = "pill LISTENING"; pillText.textContent = "Listening..."; updateVisualStatus("LISTENING", "Listening"); };
    recognition.onresult = (e) => {
      if (!continuousMicMode) return; // STOP AI pressed: late results are dead to us
      let interimText = "";
      let sawFinal = false;
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const r = e.results[i];
        if (!r || !r[0]) continue;
        if (r.isFinal) { sessionFinalText += r[0].transcript; sawFinal = true; }
        else interimText += r[0].transcript;
      }
      speechText = (sessionFinalText + " " + interimText).replace(/\s+/g, " ").trim();
      if (!speechText) return;
      // Show your words the instant they are heard (live interim).
      transcriptYou.textContent = speechText;
      clearTimeout(speechTimer);
      speechTimer = setTimeout(commitSpeech, sawFinal ? 250 : 700);
    };
    recognition.onerror = (e) => {
      isListening = false;
      if (e.error === "not-allowed" || e.error === "audio-capture") {
        continuousMicMode = false; stopBargeInMonitor(); showToast("মাইক পাওয়া যাচ্ছে না। মাইকের অনুমতি দিন।");
      }
      updateMicUi();
    };
    recognition.onend = () => {
      isListening = false;
      // Only auto-commit when continuous voice is still ON. If the user just
      // pressed STOP AI / mic-off, discard the half-heard text instead of sending it.
      if (continuousMicMode) commitSpeech();
      else { clearTimeout(speechTimer); speechText = ""; sessionFinalText = ""; suppressNextCommit = false; }
      updateMicUi();
      // Keep listening even WHILE a task runs, so Sir can steer mid-task
      // (থামো / নতুন কাজ / এটাও করো / উত্তর) — only OMNI's own voice pauses it.
      if (continuousMicMode && !isSpeakingAudio) scheduleMicRestart(120);
      else if (!isBusy && !isSpeakingAudio) { pill.className = "pill WAKE"; pillText.textContent = "Standby"; }
    };
  }

  // ---- MIC FALLBACK RECORDER (phones/browsers without SpeechRecognition) ----
  // Tap mic -> speak -> tap again: the recording is transcribed on the PC
  // (POST /api/stt) and sent as a normal command, so Sir's voice reaches OMNI
  // from ANY phone browser, even where webkitSpeechRecognition is missing.
  let fallbackRec = null;
  let fallbackChunks = [];
  let fallbackStream = null;
  async function toggleFallbackRecord() {
    if (fallbackRec && fallbackRec.state === "recording") {
      try { fallbackRec.stop(); } catch (_) {}
      return;
    }
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia || typeof MediaRecorder === "undefined") {
      showToast("এই browser-এ মাইক রেকর্ডিং সাপোর্ট নেই — Chrome ব্যবহার করুন, Sir।");
      return;
    }
    try {
      fallbackStream = await navigator.mediaDevices.getUserMedia({ audio: true });
    } catch (_) {
      showToast("মাইকের অনুমতি দিন, Sir — browser settings থেকে mic Allow করুন।");
      return;
    }
    const mime = ["audio/webm;codecs=opus", "audio/webm", "audio/mp4", "audio/ogg"].find((m) => { try { return MediaRecorder.isTypeSupported(m); } catch (_) { return false; } }) || "";
    fallbackChunks = [];
    fallbackRec = new MediaRecorder(fallbackStream, mime ? { mimeType: mime } : undefined);
    fallbackRec.ondataavailable = (e) => { if (e.data && e.data.size) fallbackChunks.push(e.data); };
    fallbackRec.onstop = async () => {
      try { fallbackStream.getTracks().forEach((tr) => tr.stop()); } catch (_) {}
      isListening = false;
      if (mic) mic.classList.remove("on");
      const blob = new Blob(fallbackChunks, { type: fallbackRec.mimeType || mime || "audio/webm" });
      fallbackRec = null; fallbackChunks = [];
      if (blob.size < 1500) { showToast("কিছু শুনতে পাইনি, Sir — আবার mic চেপে বলুন।"); return; }
      pill.className = "pill THINKING"; pillText.textContent = "শুনছি Sir — লেখা বানাচ্ছি…";
      try {
        await ensureToken();
        const res = await fetch("/api/stt", { method: "POST", headers: getHeaders(false), body: blob });
        const data = await res.json().catch(() => ({}));
        if (data.ok && data.text) {
          transcriptYou.textContent = data.text;
          input.value = data.text;
          composer.dispatchEvent(new Event("submit"));
        } else {
          showToast("কথা বুঝতে পারিনি, Sir — আবার চেষ্টা করুন।");
        }
      } catch (_) { showToast("সার্ভার সংযোগ বিচ্ছিন্ন।"); }
    };
    fallbackRec.start();
    isListening = true;
    if (mic) mic.classList.add("on");
    pill.className = "pill LISTENING"; pillText.textContent = "বলুন Sir — শেষ হলে mic আবার চাপুন";
    transcriptYou.textContent = "বলুন Mubarak Sir…";
    showToast("🎙️ রেকর্ড হচ্ছে — কথা শেষ হলে mic-এ আবার ট্যাপ করুন।");
  }

  // After STOP, ignore a START toggle for ~1s: a frustrated double-click (or the
  // click echoing right after the pointerdown fast-stop) must never flip the mic
  // straight back ON — Sir pressed STOP, it stays stopped.
  let stopGuardUntil = 0;

  function stopContinuousVoiceNow() {
    // Fully synchronous, zero awaits: state off, mic aborted, button flipped —
    // before any sound or network call. Every step is individually guarded so
    // one failure can never strand the rest.
    stopGuardUntil = Date.now() + 1200;
    continuousMicMode = false;
    try { clearMicRestart(); } catch (_) {}
    try { clearTimeout(speechTimer); } catch (_) {}
    speechText = ""; sessionFinalText = ""; suppressNextCommit = true;
    try { if (fallbackRec && fallbackRec.state === "recording") fallbackRec.stop(); } catch (_) {}
    try { stopBargeInMonitor(); } catch (_) {}
    try { stopSpeaking(); } catch (_) {}
    try { if (recognition) recognition.abort(); } catch (_) {}
    isListening = false;
    try { startAiLabel.textContent = "START AI"; startAiBtn.classList.remove("active"); } catch (_) {}
    try { updateMicUi(); } catch (_) {}
    try { pill.className = "pill WAKE"; pillText.textContent = "Standby"; } catch (_) {}
    try { updateVisualStatus("WAKE", "Standby"); } catch (_) {}
    try { showToast("STOP AI — সব বন্ধ।"); } catch (_) {}
    try { JarvisSfx.playMicSleep(); } catch (_) {}
    try { fetch("/api/stop", { method: "POST", headers: getHeaders(true) }).catch(() => {}); } catch (_) {}
  }

  async function toggleContinuousVoice() {
    // STOP is checked FIRST — before the recognition/fallback branch — so a
    // STOP click can never be diverted into starting a fallback recording.
    if (continuousMicMode) { stopContinuousVoiceNow(); return; }
    if (Date.now() < stopGuardUntil) return;
    if (!recognition) { await toggleFallbackRecord(); return; }
    // START path (the only one allowed to await the audio unlock).
    try { await unlockAudioEngine(); } catch (_) {}
    continuousMicMode = true; suppressNextCommit = false;
    // Sir's flow: START AI first lets Omni speak the startup brief (news +
    // last visit + last topic, brain-phrased); listening begins right after.
    if (speakBriefOnce()) {
      updateMicUi(); startBargeInMonitor();
      showToast("START AI — Omni বলছে, শুনুন Sir…");
      return;
    }
    if (isSpeakingAudio) {
      // Brief already auto-speaking (flushed by the unlock above) — let it
      // finish; listening starts automatically when it ends.
      updateMicUi(); startBargeInMonitor();
      showToast("START AI — Omni বলছে, শেষ হলে শুনবে…");
      return;
    }
    try { stopSpeaking(); } catch (_) {}
    try { JarvisSfx.playMicWake(); } catch (_) {}
    updateMicUi(); startBargeInMonitor();
    pill.className = "pill LISTENING"; pillText.textContent = "Listening...";
    if (!isBusy) startListeningOnce();
    showToast("START AI — শুনছি, বলুন Mubarak Sir!");
  }

  if (mic) mic.addEventListener("click", toggleContinuousVoice);
  if (startAiBtn) startAiBtn.addEventListener("click", toggleContinuousVoice);
  // Fast-stop: the moment Sir's finger lands on STOP (pointerdown, before click
  // even completes) everything dies; the click that follows is swallowed by the
  // stop guard in toggleContinuousVoice.
  function fastStopOnPointerDown() { if (continuousMicMode) stopContinuousVoiceNow(); }
  if (mic) mic.addEventListener("pointerdown", fastStopOnPointerDown);
  if (startAiBtn) startAiBtn.addEventListener("pointerdown", fastStopOnPointerDown);
  document.addEventListener("keydown", (e) => { if (e.key === "Escape" && continuousMicMode) stopContinuousVoiceNow(); });

  if (langBtn) {
    langBtn.addEventListener("click", () => {
      JarvisSfx.playClickBlip();
      voiceLang = voiceLang === "bn-BD" ? "en-US" : "bn-BD";
      langBtn.textContent = voiceLang === "bn-BD" ? "BN" : "EN";
      showToast("Language: " + (voiceLang === "bn-BD" ? "বাংলা" : "English"));
      if (continuousMicMode && isListening) { pauseListeningForSystem(); scheduleMicRestart(160); }
    });
  }

  function updateVisualStatus(visual, note) {
    if (!token) return;
    fetch("/api/visual", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ visual, note }) }).catch(() => {});
  }

  function renderModes(modes, active) {
    const safeModes = modes || { ASSISTANT: "Voice & Smart PC Control", AGENT: "9-Agent Autonomous Team" };
    if (!modesContainer) return;
    modesContainer.innerHTML = "";
    currentMode = (active && safeModes[active]) ? active : "ASSISTANT";
    applyModeUi(currentMode);
    Object.keys(safeModes).forEach((key) => {
      const btn = document.createElement("button"); btn.type = "button"; btn.className = `mode ${key === currentMode ? "on" : ""}`;
      btn.innerHTML = `<b>${key}</b><small>${key === "AGENT" ? "9-Agent Team" : "Voice & PC Control"}</small>`;
      btn.addEventListener("click", () => {
        JarvisSfx.playClickBlip();
        modesContainer.querySelectorAll(".mode").forEach((m) => m.classList.remove("on"));
        btn.classList.add("on"); currentMode = key; applyModeUi(key);
        fetch("/api/mode", { method: "POST", headers: getHeaders(true), body: JSON.stringify({ mode: key }) }).catch(() => {});
        showToast(key === "AGENT"
          ? "AGENT মোড — মাল্টি-স্টেপ কাজ নিজে নিজে করবে, Mubarak Sir।"
          : "ASSISTANT মোড — কথা বলা ও দ্রুত কন্ট্রোল।");
      });
      modesContainer.appendChild(btn);
    });
  }

  function renderSquad(squad) {
    if (!squad || !squadContainer) return;
    squadContainer.innerHTML = "";
    squad.forEach((agent) => {
      const row = document.createElement("div"); row.className = "mini-sq-row";
      const isBusyAgent = ["PLANNING", "SCANNING", "ACTING", "WAITING"].includes(agent.status);
      const isOnline = agent.status === "ACTIVE";
      const shortName = String(agent.name || "").split("-")[0];
      row.innerHTML = `<b>${escapeHtml(shortName)}</b><span class="mini-sq-st ${isBusyAgent ? "busy" : (isOnline ? "on" : "")}">${escapeHtml(agent.status)}</span>`;
      squadContainer.appendChild(row);
    });
  }

  const BP_AGENT_SHORT = { NEXUS_PLANNER: "MAIN", SPECTRA_VISION: "VISION", EXECUTOR_BOT: "EXECUTOR", GUARDIAN_CORE: "GUARDIAN" };
  const BP_STATUS_LABEL = { pending: "Pending", active: "Running", running: "Running", done: "Done", failed: "Failed" };
  const BP2_ICONS = [
    [/BROWSER/, "🌐"], [/FILE/, "📁"], [/CODE/, "💻"], [/VOICE/, "🎙️"], [/APP/, "🖱️"],
  ];
  function bp2Icon(text) {
    const s = String(text || "").toUpperCase();
    for (const [re, ic] of BP2_ICONS) if (re.test(s)) return ic;
    return "🤖";
  }
  function bp2Pill(status) {
    // Example-style pills: DONE green / RUNNING blue / PENDING amber / FAILED red.
    const st = String(status || "").toLowerCase();
    if (st === "done" || st === "ready") return ["done", "Completed"];
    if (st === "active" || st === "running") return ["active", "Running"];
    if (st === "failed") return ["failed", "Failed"];
    return ["pending", "Pending"];
  }
  function drawBpDiagram(wrap, svg, items) {
    // items: [{el, role, status}] — input / orch / sub… / final. Curved wires
    // with glowing endpoint dots like Sir's reference picture: input →
    // orchestrator, orchestrator fans out to every sub-agent card, and the
    // sub-agent cards merge down into the final output card.
    if (!wrap || !svg) return;
    if (!items || items.length < 2) { svg.innerHTML = ""; return; }
    const W = wrap.offsetWidth, H = wrap.offsetHeight;
    if (!W || !H) return;
    svg.setAttribute("viewBox", `0 0 ${W} ${H}`);
    svg.setAttribute("width", String(W));
    svg.setAttribute("height", String(H));
    const NS = "http://www.w3.org/2000/svg";
    svg.innerHTML = "";
    const dot = (el, fx, fy) => [el.offsetLeft + el.offsetWidth * fx, el.offsetTop + el.offsetHeight * fy];
    const wireDot = (cx, cy, cls) => {
      const c = document.createElementNS(NS, "circle");
      c.setAttribute("cx", String(cx)); c.setAttribute("cy", String(cy)); c.setAttribute("r", "3.6");
      c.setAttribute("class", "bp2-wire-dot " + cls);
      svg.appendChild(c);
    };
    const wire = (p1, p2, cls, lbl) => {
      const dy = Math.max(18, Math.abs(p2[1] - p1[1]) * 0.45);
      const path = document.createElementNS(NS, "path");
      path.setAttribute("class", "bp2-wire " + cls);
      path.setAttribute("d", `M ${p1[0]} ${p1[1]} C ${p1[0]} ${p1[1] + dy}, ${p2[0]} ${p2[1] - dy}, ${p2[0]} ${p2[1]}`);
      svg.appendChild(path);
      wireDot(p1[0], p1[1], cls); wireDot(p2[0], p2[1], cls);
      if (lbl) {
        const t = document.createElementNS(NS, "text");
        t.setAttribute("x", String((p1[0] + p2[0]) / 2)); t.setAttribute("y", String((p1[1] + p2[1]) / 2 - 4));
        t.setAttribute("class", "bp2-wire-label"); t.setAttribute("text-anchor", "middle");
        t.textContent = lbl;
        svg.appendChild(t);
      }
    };
    const clsFor = (toStatus, toRole, fromDone) => {
      if (toStatus === "failed") return "alert";
      if (toRole === "orch") return "orchwire";
      if (toStatus === "active" || toStatus === "running") return "active";
      if (toStatus === "done") return "traveled";
      return fromDone ? "traveled" : "";
    };
    const input = items.find((i) => i.role === "input");
    const orch = items.find((i) => i.role === "orch");
    const subs = items.filter((i) => i.role === "sub");
    const fin = items.find((i) => i.role === "final");
    if (input && orch) wire(dot(input.el, 0.78, 1), dot(orch.el, 0.78, 0), clsFor(orch.status, "orch", true));
    if (orch) subs.forEach((s, si) => wire(dot(orch.el, 0.3, 1), dot(s.el, 0.24, 0), clsFor(s.status, "sub", orch.status === "done"), si === 0 ? "Task Delegation" : ""));
    if (fin) subs.forEach((s, si) => wire(dot(s.el, 0.78, 1), dot(fin.el, 0.3, 0), clsFor(fin.status, "final", s.status === "done"), si === 0 ? "Completed Work" : ""));
    // Closed loop (like the picture): the delivered result goes back to Sir.
    if (fin && input && fin.status === "done") {
      const a = dot(fin.el, 0, 0.62), b = dot(input.el, 0, 0.5);
      const path = document.createElementNS(NS, "path");
      path.setAttribute("class", "bp2-wire traveled loopback");
      path.setAttribute("d", `M ${a[0]} ${a[1]} C 6 ${a[1]}, 6 ${b[1]}, ${b[0]} ${b[1]}`);
      svg.appendChild(path);
      wireDot(a[0], a[1], "traveled"); wireDot(b[0], b[1], "traveled");
    }
    if (!subs.length && orch && fin) wire(dot(orch.el, 0.5, 1), dot(fin.el, 0.5, 0), clsFor(fin.status, "final", orch.status === "done"));
  }

  function bp2Card(cls, icon, eyebrow, pillCls, pillTxt, title, bullets) {
    const card = document.createElement("div");
    card.className = "bp2-card " + cls;
    const head = document.createElement("div"); head.className = "bp2-head";
    const ic = document.createElement("span"); ic.className = "bp2-icon"; ic.textContent = icon;
    const eb = document.createElement("span"); eb.className = "bp2-eyebrow"; eb.textContent = eyebrow;
    const pill = document.createElement("span"); pill.className = "bp2-pill " + pillCls; pill.textContent = pillTxt;
    head.append(ic, eb, pill);
    card.appendChild(head);
    if (title) {
      const t = document.createElement("div"); t.className = "bp2-title"; t.textContent = title;
      card.appendChild(t);
    }
    const list = (bullets || []).filter((b) => String(b || "").trim());
    if (list.length) {
      const ul = document.createElement("ul"); ul.className = "bp2-bullets";
      list.forEach((b) => { const li = document.createElement("li"); li.textContent = b; ul.appendChild(li); });
      card.appendChild(ul);
    }
    return card;
  }

  function flashBlueprintPanel() {
    if (!blueprintPanel) return;
    if (bp2Scroll) bp2Scroll.scrollTop = 0;
    blueprintPanel.scrollIntoView({ behavior: "smooth", block: "nearest" });
    blueprintPanel.classList.remove("bp2-flash");
    void blueprintPanel.offsetWidth;
    blueprintPanel.classList.add("bp2-flash");
  }
  if (blueprintMini) blueprintMini.addEventListener("click", () => { JarvisSfx.playClickBlip(); flashBlueprintPanel(); });

  if (!window.__bpResizeWired) {
    window.__bpResizeWired = true;
    window.addEventListener("resize", () => {
      const wrap = blueprintList && blueprintList.querySelector(".bp2-wrap");
      const svg = wrap && wrap.querySelector(".bp2-wires");
      if (!wrap || !svg) return;
      const items = Array.from(wrap.querySelectorAll(".bp2-card[data-bp2-role]")).map((c) => ({
        el: c, role: c.dataset.bp2Role,
        status: c.classList.contains("failed") ? "failed" : c.classList.contains("active") ? "active" : c.classList.contains("done") ? "done" : ""
      }));
      drawBpDiagram(wrap, svg, items);
    });
  }

  function renderBlueprint(bp, queue) {
    const steps = (bp && bp.steps) || [];
    if (blueprintMini) {
      blueprintMini.innerHTML = "";
      steps.slice(0, 5).forEach((s) => {
        const row = document.createElement("div");
        row.className = "bp-mini-row " + (s.status || "");
        row.innerHTML = `<span class="bp-dot"></span><b>${escapeHtml(s.worker_label || BP_AGENT_SHORT[s.agent] || s.agent || "")}</b><span>${escapeHtml(s.task || "")}</span>`;
        blueprintMini.appendChild(row);
      });
    }
    if (blueprintList) {
      blueprintList.innerHTML = "";
      if (!steps.length) {
        blueprintList.appendChild(bp2Card("", "🧭", "BLUEPRINT", "pending", "Pending", "নকশা এখনো তৈরি হয়নি",
          ["Agent Mode-এ কাজ দিলেই এখানে ধাপে ধাপে নকশা দেখা যাবে।"]));
      } else {
        // Sir's example diagram — inline in the side panel, no floating
        // window: USER TASK INPUT → MAIN ORCHESTRATOR → SUB-AGENT cards →
        // FINAL OUTPUT, joined by curved glowing wires. All text inside cards.
        const wrap = document.createElement("div"); wrap.className = "bp2-wrap";
        const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
        svg.classList.add("bp2-wires");
        svg.setAttribute("aria-hidden", "true");
        wrap.appendChild(svg);
        const items = [];
        const add = (card, role, status) => {
          card.dataset.bp2Role = role;
          wrap.appendChild(card);
          items.push({ el: card, role, status: status || "" });
        };
        const allDone = steps.every((s) => s.status === "done");
        const anyFailed = steps.some((s) => s.status === "failed");
        // 1) User task input (Sir → Omni, like the picture's client card)
        {
          const finished = bp.plan_only || bp.status === "done" || allDone;
          const bullets = [];
          if (bp.mode) bullets.push("Mode: " + bp.mode);
          bullets.push(steps.length + " ধাপের কাজ");
          add(bp2Card("bp2-input done", "👤", "USER • CLIENT", "done", finished ? "Completed" : "Active", bp.goal || "", bullets), "input", "done");
        }
        // 2) Main orchestrator
        {
          const working = !allDone && !bp.plan_only;
          const workers = [...new Set(steps.map((s) => s.worker_label || s.agent || "").filter(Boolean))];
          const bullets = [
            "1. " + steps.length + " ধাপে ভাগ করে Officer-দের দায়িত্ব দেওয়া",
            "2. সবার কাজ জমা নিয়ে চূড়ান্ত ফল তৈরি",
            workers.length ? "Officer: " + workers.slice(0, 3).join(" • ") : "",
            bp.plan_only ? "শুধু নকশা — কাজ শুরু হয়নি" : "",
          ];
          add(bp2Card("bp2-orch" + (working ? " active" : " done"), "🧭", "MAIN ORCHESTRATOR",
            working ? "orch" : "done", working ? "Orchestrating" : "Completed",
            "OMNI Orchestrator", bullets), "orch", working ? "active" : "done");
        }
        // 3) Sub-agent cards (one per plan step)
        steps.forEach((s) => {
          const [pc, pt] = bp2Pill(s.status);
          const bullets = [];
          if (s.report) bullets.push(s.report);
          else if (s.status === "active") bullets.push("কাজ চলছে…");
          else if (s.status === "failed") bullets.push("থেমে গেছে — Sir-কে জানানো হয়েছে");
          add(bp2Card(s.status || "", bp2Icon((s.worker || "") + " " + (s.worker_label || "") + " " + (s.agent || "")),
            (s.worker_label || s.agent || "SUB-AGENT").toUpperCase(), pc, pt, s.task || "", bullets), "sub", s.status || "");
        });
        // 4) Final output
        {
          const st = bp.status || "";
          const ready = bp.plan_only || st === "done" || allDone;
          const cls = ready ? "done" : anyFailed ? "failed" : "active";
          const [pc, pt] = ready ? ["done", "Ready"] : anyFailed ? ["failed", "Failed"] : ["active", "Running"];
          const doneCount = steps.filter((s) => s.status === "done").length;
          const lastReport = [...steps].reverse().map((s) => s.report).find(Boolean) || "";
          const bullets = [doneCount + "/" + steps.length + " ধাপ সম্পন্ন"];
          if (lastReport && !ready) bullets.push(lastReport);
          if (bp.plan_only) bullets.push(steps.length + " ধাপের নকশা তৈরি");
          else if (ready) bullets.push("ডেলিভারি তৈরি — Sir-এর হাতে তুলে দেওয়া হলো");
          add(bp2Card("bp2-final " + cls, "📦", "FINAL OUTPUT", pc, pt, bp.plan_only ? "Blueprint Ready" : (ready ? "Final Delivery to Sir" : "Final Result"), bullets), "final", cls);
        }
        blueprintList.appendChild(wrap);
        requestAnimationFrame(() => drawBpDiagram(wrap, svg, items));
        const goalKey = String(bp.goal || "");
        if (goalKey && renderBlueprint._lastGoal !== goalKey) {
          renderBlueprint._lastGoal = goalKey;
          if (bp2Scroll) bp2Scroll.scrollTop = 0;
        }
      }
    }
    renderQueue(queue);
  }

  // ---- OMNI ARCHITECTURE (Phase 5): 9-agent nodes, travel lights, meeting ----
  const ARCH_NODES = [
    { id: "PLANNER", name: "Planner", icon: "🧭", duty: "আদেশ বুঝে ধাপে ধাপে Plan বানানো", x: 50, y: 9 },
    { id: "TASK_DIVIDER", name: "Task Divider", icon: "🔀", duty: "Plan ভাগ করে Worker ঠিক করা", x: 81, y: 17 },
    { id: "BROWSER_WORKER", name: "Browser Worker", icon: "🌐", duty: "Browser-এ খোঁজা ও ওয়েব কাজ", x: 90, y: 44 },
    { id: "FILE_WORKER", name: "File Worker", icon: "📁", duty: "File পড়া, লেখা, সাজানো", x: 82, y: 73 },
    { id: "CODE_WORKER", name: "Code Worker", icon: "💻", duty: "Code লেখা ও ভুল ঠিক", x: 63, y: 89 },
    { id: "APP_WORKER", name: "App Worker", icon: "🖱️", duty: "App খোলা ও Mouse/Keyboard চালানো", x: 37, y: 89 },
    { id: "VOICE_WORKER", name: "Voice Worker", icon: "🎙️", duty: "কথা বলা ও শোনা", x: 18, y: 73 },
    { id: "CHECKER", name: "Checker", icon: "🔍", duty: "Screen ও Result যাচাই করা", x: 10, y: 44 },
    { id: "MEMORY_AGENT", name: "Memory", icon: "🧠", duty: "সব মনে রাখা (Task Memory)", x: 19, y: 17 },
  ];
  const ARCH_MEET = { x: 50, y: 48 };
  const archStageEl = document.getElementById("archStage");
  const archWiresEl = document.getElementById("archWires");
  const archBubbleEl = document.getElementById("archBubble");
  const meetingSpotEl = document.getElementById("meetingSpot");
  const archNodeEls = {};
  let archBuilt = false;
  let archLastWorker = null;
  let archPrevSteps = {};
  let archLastBpKey = null;
  let archBubbleTimer = null;
  let checkerHadFail = false;

  function archPos(id) {
    if (id === "MEETING") return ARCH_MEET;
    const n = ARCH_NODES.find((a) => a.id === id);
    return n ? { x: n.x, y: n.y } : null;
  }

  function buildArch() {
    if (!archStageEl || archBuilt) return;
    archBuilt = true;
    const W = 800, H = 560;
    const px = (pt) => [(pt.x / 100 * W).toFixed(1), (pt.y / 100 * H).toFixed(1)];
    const wirePairs = [
      ["PLANNER", "TASK_DIVIDER"], ["TASK_DIVIDER", "BROWSER_WORKER"], ["TASK_DIVIDER", "FILE_WORKER"],
      ["TASK_DIVIDER", "CODE_WORKER"], ["TASK_DIVIDER", "APP_WORKER"], ["TASK_DIVIDER", "VOICE_WORKER"],
      ["BROWSER_WORKER", "CHECKER"], ["FILE_WORKER", "CHECKER"], ["CODE_WORKER", "CHECKER"],
      ["APP_WORKER", "CHECKER"], ["VOICE_WORKER", "CHECKER"], ["CHECKER", "MEMORY_AGENT"],
      ["PLANNER", "MEMORY_AGENT"],
    ];
    let svg = "";
    wirePairs.forEach(([a, b]) => {
      const pa = px(archPos(a)), pb = px(archPos(b));
      svg += `<line class="arch-wire" x1="${pa[0]}" y1="${pa[1]}" x2="${pb[0]}" y2="${pb[1]}"/>`;
    });
    const pm = px(ARCH_MEET);
    ARCH_NODES.forEach((n) => {
      const pn = px(n);
      svg += `<line class="arch-wire meet" x1="${pn[0]}" y1="${pn[1]}" x2="${pm[0]}" y2="${pm[1]}"/>`;
    });
    if (archWiresEl) archWiresEl.innerHTML = svg;
    ARCH_NODES.forEach((n, i) => {
      const el = document.createElement("div");
      el.className = "arch-node";
      el.id = "archNode-" + n.id;
      el.style.left = n.x + "%";
      el.style.top = n.y + "%";
      el.style.animationDelay = (i * 70) + "ms";
      el.innerHTML = `<div class="node-orb">${n.icon}</div><div class="node-name">${n.name}</div><div class="node-task"></div>`;
      el.addEventListener("click", () => {
        const taskEl = el.querySelector(".node-task");
        const taskTxt = taskEl ? taskEl.textContent : "";
        archShowBubble(`<b>${n.name}</b> — ${n.duty}${taskTxt ? `<br>${escapeHtml(taskTxt)}` : ""}`, 5000);
        JarvisSfx.playClickBlip();
      });
      archStageEl.appendChild(el);
      archNodeEls[n.id] = el;
    });
  }

  function archSetNode(id, status, task) {
    const el = archNodeEls[id];
    if (!el) return;
    const s = String(status || "").toUpperCase();
    el.classList.toggle("is-active", ["RUNNING", "PLANNING", "THINKING", "ACTING", "SCANNING", "ACTIVE"].includes(s));
    el.classList.toggle("is-done", s === "DONE" || s === "STANDBY");
    el.classList.toggle("is-failed", s === "FAILED");
    el.classList.toggle("is-speaking", id === "VOICE_WORKER" && s === "RUNNING");
    if (task !== undefined) {
      const taskEl = el.querySelector(".node-task");
      if (taskEl) taskEl.textContent = task || "";
    }
  }

  function archShowBubble(html, holdMs) {
    if (!archBubbleEl) return;
    archBubbleEl.innerHTML = html;
    archBubbleEl.hidden = false;
    if (archBubbleTimer) clearTimeout(archBubbleTimer);
    if (holdMs === undefined || holdMs > 0) archBubbleTimer = setTimeout(() => { archBubbleEl.hidden = true; }, holdMs === undefined ? 4200 : holdMs);
  }

  function travelLight(fromId, toId, kind) {
    // kind: "go" (cyan outbound) | "return" (green) | "alert" (red)
    if (!archStageEl || !archVisible()) return;
    const a = archPos(fromId), b = archPos(toId);
    if (!a || !b) return;
    try { JarvisSfx.playTravelWhoosh(kind === "return"); } catch (_) {}
    const dot = document.createElement("div");
    dot.className = "travel-dot" + (kind === "return" ? " return" : kind === "alert" ? " alert" : "");
    archStageEl.appendChild(dot);
    const mx = (a.x + b.x) / 2 - (b.y - a.y) * 0.08;
    const my = (a.y + b.y) / 2 + (b.x - a.x) * 0.08;
    const dur = cinemaOn() ? 850 : 60;
    const t0 = performance.now();
    const stepFn = (now) => {
      const tt = Math.min(1, (now - t0) / dur);
      const u = 1 - tt;
      dot.style.left = (u * u * a.x + 2 * u * tt * mx + tt * tt * b.x) + "%";
      dot.style.top = (u * u * a.y + 2 * u * tt * my + tt * tt * b.y) + "%";
      if (tt < 1) requestAnimationFrame(stepFn);
      else {
        dot.remove();
        archSetNode(toId, kind === "alert" ? "FAILED" : "DONE");
      }
    };
    requestAnimationFrame(stepFn);
  }

  function gatherMeeting(questionText) {
    if (meetingSpotEl) meetingSpotEl.classList.add("gathering");
    ARCH_NODES.forEach((n, i) => {
      setTimeout(() => travelLight(n.id, "MEETING", "go"), i * 110);
    });
    if (questionText) archShowBubble(`<b>Planner</b>: ${escapeHtml(String(questionText).slice(0, 160))}`, 0);
    try { JarvisSfx.playMeetingChime(); } catch (_) {}
  }

  function clearMeeting() {
    if (meetingSpotEl) meetingSpotEl.classList.remove("gathering");
    if (archBubbleEl) archBubbleEl.hidden = true;
  }

  function placeArchStage(mode) {
    // Phase 6: ONE architecture stage, two homes. Agent Mode -> inline on the
    // home screen (orb's place); Assistant Mode -> back inside the (hidden)
    // overlay, so no agent UI can show there.
    if (!archStageEl) return;
    const slot = document.getElementById("archHomeSlot");
    const hint = document.getElementById("archHint");
    const wrap = hint ? hint.parentElement : null;
    if (mode === "AGENT") {
      buildArch();
      if (slot) { slot.appendChild(archStageEl); slot.hidden = false; }
    } else {
      if (slot) slot.hidden = true;
      if (wrap && archStageEl.parentElement !== wrap) wrap.insertBefore(archStageEl, hint);
    }
  }

  function applyModeUi(mode) {
    const m = mode === "AGENT" ? "AGENT" : "ASSISTANT";
    document.body.classList.toggle("mode-agent", m === "AGENT");
    document.body.classList.toggle("mode-assistant", m !== "AGENT");
    placeArchStage(m);
    if (m === "ASSISTANT") {
      const ov = document.getElementById("archOverlay");
      if (ov) ov.hidden = true;
      clearMeeting();
    }
  }

  function archVisible() {
    const ov = document.getElementById("archOverlay");
    if (ov && !ov.hidden) return true;
    return currentMode === "AGENT";  // inline home stage in Agent Mode
  }

  function openArch() {
    buildArch();
    if (currentMode === "AGENT") {
      // Architecture already lives on the home screen in Agent Mode.
      placeArchStage("AGENT");
      try { loadState(); } catch (_) {}
      return;
    }
    const ov = document.getElementById("archOverlay");
    if (ov) ov.hidden = false;
    try { loadState(); } catch (_) {}
  }

  function archOnAgentActivity(d) {
    if (!d || !d.role) return;
    archSetNode(d.role, d.status, d.task);
    const role = d.role, st = String(d.status || "").toUpperCase();
    if (st === "RUNNING" || st === "PLANNING") {
      if (role === "TASK_DIVIDER") travelLight("PLANNER", "TASK_DIVIDER", "go");
      else if (role.endsWith("_WORKER") && role !== "VOICE_WORKER") { travelLight("TASK_DIVIDER", role, "go"); archLastWorker = role; }
      else if (role === "CHECKER" && archLastWorker) travelLight(archLastWorker, "CHECKER", "go");
    } else if (st === "FAILED") {
      if (role === "CHECKER") {
        checkerHadFail = true;
        try { JarvisSfx.playCheckerFail(); } catch (_) {}
        if (archLastWorker) {
          travelLight("CHECKER", archLastWorker, "alert");
          archShowBubble(`<b>Checker</b>: ${escapeHtml(d.task || "ভুল ধরা পড়লো — আবার ঠিক করে চেষ্টা করছি")}`, 4500);
        }
      } else if (role.endsWith("_WORKER")) {
        archLastWorker = role;
        setTimeout(() => travelLight(role, "CHECKER", "alert"), 350);
      }
    } else if (st === "DONE") {
      if (role === "CHECKER") {
        if (checkerHadFail) {
          checkerHadFail = false;
          try { JarvisSfx.playFixSweep(); } catch (_) {}
          if (archLastWorker) travelLight("CHECKER", archLastWorker, "return");
        } else {
          try { JarvisSfx.playCheckerOk(); } catch (_) {}
        }
      } else if (role === "MEMORY_AGENT") {
        try { JarvisSfx.playMemorySave(); } catch (_) {}
        travelLight("CHECKER", "MEMORY_AGENT", "return");
      } else if (role.endsWith("_WORKER") && role !== "VOICE_WORKER") {
        travelLight(role, "TASK_DIVIDER", "return");
      }
    }
  }

  function archOnBlueprint(bp) {
    if (!bp || !bp.goal) return;
    const steps = bp.steps || [];
    const key = bp.goal + "|" + steps.length;
    if (archLastBpKey !== key) {
      archLastBpKey = key;
      archShowBubble(`<b>Planner</b>: নকশা তৈরি — ${escapeHtml(String(bp.goal).slice(0, 90))}`, 5000);
      try { JarvisSfx.playSplitClicks(); } catch (_) {}
      steps.slice(0, 6).forEach((s, i) => setTimeout(() => { try { JarvisSfx.playPlanBeep(i); } catch (_) {} }, i * 160));
    }
    steps.forEach((s, i) => {
      const prev = archPrevSteps[i];
      if (s.worker) {
        if (s.status === "active" || s.status === "running") {
          if (prev !== "active" && prev !== "running") {
            travelLight("TASK_DIVIDER", s.worker, "go");
            archLastWorker = s.worker;
            archShowBubble(`<b>${escapeHtml(s.worker_label || s.worker)}</b>: ${escapeHtml(String(s.task || "").slice(0, 110))}`, 4000);
          }
          archSetNode(s.worker, "RUNNING", s.task);
        } else if (s.status === "failed" && prev !== "failed") {
          archSetNode(s.worker, "FAILED", s.report || s.task);
          travelLight(s.worker, "CHECKER", "alert");
          archLastWorker = s.worker;
        } else if (s.status === "done" && prev !== "done") {
          archSetNode(s.worker, "DONE", s.report || s.task);
        }
      }
      archPrevSteps[i] = s.status;
    });
  }

  function archApplySnapshot(snap) {
    if (!snap) return;
    const act = snap.agent_activity || {};
    Object.keys(act).forEach((role) => archSetNode(role, act[role].status, act[role].task));
    const bp = snap.blueprint;
    if (bp && bp.steps) {
      bp.steps.forEach((s) => {
        if (!s.worker) return;
        const st = (s.status === "active" || s.status === "running") ? "RUNNING" : s.status === "done" ? "DONE" : s.status === "failed" ? "FAILED" : "STANDBY";
        if (!act[s.worker]) archSetNode(s.worker, st, s.report || s.task);
      });
    }
    if (snap.ask_pending && snap.ask_pending.question && meetingSpotEl) {
      meetingSpotEl.classList.add("gathering");
      archShowBubble(`<b>Planner</b>: ${escapeHtml(String(snap.ask_pending.question).slice(0, 160))}`, 0);
    }
  }

  const archCloseBtn = document.getElementById("archCloseBtn");
  if (archCloseBtn) archCloseBtn.addEventListener("click", () => {
    const ov = document.getElementById("archOverlay");
    if (ov) ov.hidden = true;
    clearMeeting();
  });
  const archListBtn = document.getElementById("archListBtn");
  if (archListBtn) archListBtn.addEventListener("click", () => { flashBlueprintPanel(); });

  // ---- Cinema + SFX settings (Phase 5) ----
  function cinemaOn() {
    try { return localStorage.getItem("omni_cinema_anim") !== "off"; } catch (_) { return true; }
  }
  function applyCinema() {
    document.body.classList.toggle("no-cinema", !cinemaOn());
    const sel = document.getElementById("cinemaAnimToggle");
    if (sel) sel.value = cinemaOn() ? "on" : "off";
    if (cinemaOn() && phoneEl) {
      phoneEl.classList.remove("cinema-intro");
      void phoneEl.offsetWidth;
      phoneEl.classList.add("cinema-intro");
    }
  }
  const cinemaSel = document.getElementById("cinemaAnimToggle");
  if (cinemaSel) cinemaSel.addEventListener("change", () => {
    try { localStorage.setItem("omni_cinema_anim", cinemaSel.value); } catch (_) {}
    applyCinema();
    showToast(cinemaSel.value === "on" ? "🎬 Cinema animation চালু।" : "🎬 Cinema animation বন্ধ (weak PC mode)।");
  });
  const sfxRange = document.getElementById("sfxVolumeRange");
  const sfxLabel = document.getElementById("sfxVolumeLabel");
  let sfxVolInit = 70;
  try {
    const sv = Number(localStorage.getItem("omni_sfx_volume"));
    if (!Number.isNaN(sv) && sv >= 0 && sv <= 100) sfxVolInit = sv;
  } catch (_) {}
  JarvisSfx.setSfxVolume(sfxVolInit / 100);
  if (sfxRange) {
    sfxRange.value = String(sfxVolInit);
    if (sfxLabel) sfxLabel.textContent = sfxVolInit + "%";
    sfxRange.addEventListener("input", () => {
      const v = Number(sfxRange.value) || 0;
      if (sfxLabel) sfxLabel.textContent = v + "%";
      JarvisSfx.setSfxVolume(v / 100);
      try { localStorage.setItem("omni_sfx_volume", String(v)); } catch (_) {}
    });
  }
  applyCinema();

  // ---- STARTUP BRIEFING (Phase 7): reminder + top news, spoken after unlock ----
  const startupBriefCard = document.getElementById("startupBriefCard");
  const startupBriefTime = document.getElementById("startupBriefTime");
  const startupReminderEl = document.getElementById("startupReminder");
  const startupNewsListEl = document.getElementById("startupNewsList");
  const startupNewsEmptyEl = document.getElementById("startupNewsEmpty");
  const startupNewsLoadingEl = document.getElementById("startupNewsLoading");
  const startupSpeakBtn = document.getElementById("startupSpeakBtn");
  const startupBriefToggle = document.getElementById("startupBriefToggle");
  const startupNewsToggle = document.getElementById("startupNewsToggle");
  let currentStartupBrief = null;
  let startupSpokenKey = "";

  function syncStartupSettings(settings) {
    if (!settings) return;
    if (startupBriefToggle && settings.brief !== undefined) startupBriefToggle.value = settings.brief ? "on" : "off";
    if (startupNewsToggle && settings.news !== undefined) startupNewsToggle.value = settings.news ? "on" : "off";
  }

  // Sir's START AI flow: press START AI → Omni speaks the brief (news +
  // last visit + what he was doing, all brain-phrased) → then it listens.
  function speakBriefOnce() {
    const brief = currentStartupBrief;
    if (!brief || brief.complete === false || !brief.speech_text) return false;
    const key = brief.id || brief.speech_text;
    if (!key || key === startupSpokenKey || isVoiceMuted) return false;
    if (isBusy || isSpeakingAudio) return false;
    startupSpokenKey = key;
    pendingStartupSpeechText = "";
    let listeningStarted = false;
    const beginListening = () => {
      if (listeningStarted) return;
      listeningStarted = true;
      if (continuousMicMode && !isBusy) {
        pill.className = "pill LISTENING"; pillText.textContent = "Listening...";
        startListeningOnce();
      }
    };
    const started = speakStartupText(brief.speech_text, beginListening);
    // If speaking couldn't start at all (locked audio etc.), don't leave
    // Sir waiting forever — begin listening anyway (brief stays queued).
    Promise.resolve(started).then((ok) => { if (ok === false) beginListening(); }).catch(() => beginListening());
    return true;
  }

  function queueStartupSpeech(text) {
    const clean = cleanTextForSpeech(text);
    if (!clean || isVoiceMuted) return;
    pendingStartupSpeechText = clean;
    // Try to start sound right away (the desktop app window allows autoplay);
    // unlockAudioEngine flushes the pending brief speech the moment the
    // context is running — on load, on first tap, or when Sir goes idle.
    unlockAudioEngine();
    const c = getOrCreateAudioCtx(false);
    if (!c) return;
    if (c.state === "running") {
      if (pendingStartupSpeechText === clean && !isBusy && !isSpeakingAudio) {
        pendingStartupSpeechText = "";
        speakStartupText(clean);
      }
    } else if (audioUnlockBanner) {
      audioUnlockBanner.hidden = false;  // first tap/click unlocks the sound
    }
  }

  async function speakStartupText(rawText, onDone = null) {
    const text = cleanTextForSpeech(rawText);
    if (!text || isVoiceMuted || !token) return false;
    if (isBusy || isSpeakingAudio) { pendingStartupSpeechText = text; return false; }
    stopSpeaking();
    isSpeakingAudio = true; window.__omniSpeaking = true; speakingStartedAt = performance.now(); pauseListeningForSystem();
    const controller = new AbortController(); activeTtsAbort = controller;
    const finish = () => {
      if (activeAudioSource) { try { activeAudioSource.stop(); } catch (_) {} activeAudioSource = null; }
      isSpeakingAudio = false; window.__omniSpeaking = false;
      if (!isListening && !isBusy) { pill.className = "pill WAKE"; pillText.textContent = "Standby"; }
      scheduleMicRestart(200);
      if (onDone) { const _cb = onDone; onDone = null; try { _cb(); } catch (_) {} }
    };
    try {
      const res = await fetch("/api/tts", {
        method: "POST", headers: getHeaders(true),
        body: JSON.stringify({ text, model: currentTtsModel, voice: currentTtsVoice }),
        signal: controller.signal
      });
      if (!res.ok) throw new Error("TTS failed");
      const arrBuf = await res.arrayBuffer();
      if (controller.signal.aborted) return false;
      const ctx = getOrCreateAudioCtx(false);
      if (!ctx) { pendingStartupSpeechText = text; finish(); return false; }
      if (ctx.state === "suspended") { try { await ctx.resume(); } catch (_) {} }
      if (ctx.state !== "running") { pendingStartupSpeechText = text; finish(); return false; }
      if (controller.signal.aborted) return false;
      speakingStartedAt = performance.now();
      JarvisSfx.playVoiceComm();
      pill.className = "pill SPEAKING"; pillText.textContent = `Speaking (${currentTtsVoice})`;
      playSpeechBytes(arrBuf, finish);
      return true;
    } catch (_) {
      if (!controller.signal.aborted) pendingStartupSpeechText = text;
      finish();
      return false;
    } finally {
      if (activeTtsAbort === controller && !activeAudioSource) activeTtsAbort = null;
    }
  }

  function renderStartupBrief(brief, opts) {
    const speak = !opts || opts.speak !== false;
    currentStartupBrief = brief || null;
    if (brief && brief.settings) syncStartupSettings(brief.settings);
    if (!startupBriefCard) return;
    const items = (brief && brief.news) || [];
    const hasText = Boolean(brief && (brief.reminder || items.length || brief.speech_text));
    if (!brief || brief.enabled === false || !hasText) {
      startupBriefCard.hidden = true;
      if (brief && brief.enabled === false) pendingStartupSpeechText = "";
      return;
    }
    startupBriefCard.hidden = false;
    if (startupBriefTime) startupBriefTime.textContent = brief.generated_at ? `আজ ${brief.generated_at}` : "";
    if (startupReminderEl) startupReminderEl.textContent = [brief.visit_line, brief.reminder].filter(Boolean).join(" ");
    if (startupNewsListEl) {
      startupNewsListEl.innerHTML = "";
      items.forEach((item) => {
        const li = document.createElement("li");
        const title = String(item.title_bn || item.title || "").trim();
        if (!title) return;
        if (item.link) {
          const a = document.createElement("a");
          a.href = item.link; a.target = "_blank"; a.rel = "noopener noreferrer";
          a.textContent = title;
          li.appendChild(a);
        } else {
          li.textContent = title;
        }
        if (item.source) {
          const s = document.createElement("span");
          s.className = "news-source"; s.textContent = item.source;
          li.appendChild(s);
        }
        startupNewsListEl.appendChild(li);
      });
    }
    const newsEnabled = !(brief.settings && brief.settings.news === false);
    if (startupNewsLoadingEl) startupNewsLoadingEl.hidden = brief.complete !== false;
    if (startupNewsEmptyEl) startupNewsEmptyEl.hidden = items.length > 0 || brief.complete === false || !newsEnabled;
    const speech = brief.speech_text || "";
    const key = brief.id || speech;
    if (speech && brief.complete !== false && key && key !== startupSpokenKey) {
      startupSpokenKey = key;
      // Sir: the moment the app opens and the brief is ready, Omni starts
      // speaking on his own — START AI press not required. queueStartupSpeech
      // unlocks audio now and speaks on the first tap if sound is still locked.
      queueStartupSpeech(speech);
    }
  }

  if (startupSpeakBtn) startupSpeakBtn.addEventListener("click", async () => {
    const text = currentStartupBrief && currentStartupBrief.speech_text;
    if (!text) { showToast("শোনার মতো startup brief নেই।"); return; }
    if (isVoiceMuted) { showToast("ভয়েস mute আছে — 🔊 বাটনে চালু করুন।"); return; }
    const ok = await unlockAudioEngine();
    if (ok) { pendingStartupSpeechText = ""; speakStartupText(text); }
    else { pendingStartupSpeechText = cleanTextForSpeech(text); showToast("Browser sound unlock হয়নি — একবার tap করুন।"); }
  });

  async function saveStartupSettingsFromUi() {
    const brief = startupBriefToggle ? startupBriefToggle.value === "on" : true;
    const newsOn = startupNewsToggle ? startupNewsToggle.value === "on" : true;
    try {
      const res = await fetch("/api/startup-settings", {
        method: "POST", headers: getHeaders(true),
        body: JSON.stringify({ brief, news: newsOn })
      });
      if (!res.ok) throw new Error("HTTP " + res.status);
      const d = await res.json();
      syncStartupSettings(d.settings);
      if (d.startup_brief) renderStartupBrief(d.startup_brief, { speak: false });
      showToast(brief ? "Startup briefing চালু।" : "Startup briefing বন্ধ।");
    } catch (_) { showToast("Startup setting save হয়নি।"); }
  }
  if (startupBriefToggle) startupBriefToggle.addEventListener("change", saveStartupSettingsFromUi);
  if (startupNewsToggle) startupNewsToggle.addEventListener("change", saveStartupSettingsFromUi);

  function renderQueue(queue) {
    const items = Array.isArray(queue) ? queue : [];
    const label = items.length ? `⏳ কিউতে বাকি: ${items.join(" • ")}` : "";
    if (queueLine) { queueLine.hidden = !items.length; queueLine.textContent = label; }
    if (blueprintQueue) { blueprintQueue.hidden = !items.length; blueprintQueue.textContent = label; }
  }

  function renderLive(d) {
    if (!d || !d.text) return;
    lastLiveText = d.text;
    const full = "▶ " + d.text + (d.window ? `  •  ${d.window}` : "");
    if (floatLive) floatLive.textContent = full;
    if (screenShareActivity) screenShareActivity.textContent = full;
    if (isBusy && pillText) pillText.textContent = d.text;
  }

  function showAskUser(d) {
    const q = (d && d.question) || "";
    if (!q) return;
    appendChat("omni", q);
    transcriptOmni.textContent = q;
    showToast("OMNI জিজ্ঞাসা করছে — উত্তর বলুন বা লিখুন, Sir।");
    pill.className = "pill THINKING"; pillText.textContent = "Sir-এর উত্তর অপেক্ষায়…";
    if (chatOverlay.hidden) { chatOverlay.hidden = false; }
    if (input) input.placeholder = "OMNI-কে উত্তর দিন, Sir…";
  }

  if (cardSquad) cardSquad.addEventListener("click", () => { JarvisSfx.playClickBlip(); openArch(); });

  function playSfxForLog(entry) {
    if (!entry || isVoiceMuted) return;
    const tag = String(entry.tag || "").toUpperCase();
    const txt = String(entry.text || "").toUpperCase();
    if (tag === "PLAN") {
      if (txt.startsWith("SEARCH_WEB")) { JarvisSfx.playPortalOpen(); JarvisSfx.playBrowserSearch(); }
      else if (txt.startsWith("OPEN_APP") || txt.startsWith("OPEN_URL") || txt.startsWith("FOCUS_WINDOW")) JarvisSfx.playPortalOpen();
      else if (txt.startsWith("CLICK")) { JarvisSfx.playClickBlip(); JarvisSfx.playMouseClick(); }
      else if (txt.startsWith("TYPE")) JarvisSfx.playTypeTok();
      else if (txt.startsWith("SCROLL")) JarvisSfx.playScrollGlide();
      else if (txt.startsWith("DONE")) JarvisSfx.playUplinkConfirm();
    } else if (tag === "REMOTE") { JarvisSfx.playUplinkConfirm(); }
    else if (tag === "DO" && txt.includes("Wrote")) JarvisSfx.playMemorySave();
  }

  function appendLog(entry, playSound = false) {
    const div = document.createElement("div"); div.className = entry.tag;
    div.innerHTML = `<em>[${escapeHtml(entry.t)}] [${escapeHtml(entry.tag)}]</em> ${escapeHtml(entry.text)}`;
    logContainer.appendChild(div); logContainer.scrollTop = logContainer.scrollHeight;
    if (playSound) playSfxForLog(entry);
  }

  // ---- SSE STREAM ----
  function connectStream() {
    if (eventSource) { eventSource.close(); eventSource = null; }
    if (!token) return;
    eventSource = new EventSource(`/api/stream?token=${encodeURIComponent(token)}`);
    eventSource.onmessage = (e) => {
      try {
        const payload = JSON.parse(e.data);
        const ev = payload.event; const d = payload.data || {};
        if (ev === "state") {
          if (d.visual && !isSpeakingAudio) pill.className = `pill ${d.visual}`;
          if (d.note && !isSpeakingAudio) pillText.textContent = d.note;
          if (d.visual === "THINKING") JarvisSfx.playScanPulse();
        } else if (ev === "window_mode") {
          if (!isRemote && typeof d.float === "boolean") applyFloatUiState(d.float, d.topmost);
        } else if (ev === "remote") {
          if (!isRemote && !settingOverlay.hidden) renderRemoteInfo(d);
        } else if (ev === "persona") {
          if (d.voice) { currentTtsVoice = d.voice; if (voiceBadge) voiceBadge.textContent = `🎙️ ${d.voice}`; syncAvatarToVoiceGender(d.voice); }
          syncAvatarToPersona(d.gender);
        } else if (ev === "voice") {
          if (d.model) currentTtsModel = d.model;
          if (d.voice) { currentTtsVoice = d.voice; if (voiceBadge) voiceBadge.textContent = `🎙️ ${currentTtsVoice}`; }
        } else if (ev === "busy") {
          const _wasBusy = isBusy; isBusy = Boolean(d.busy); if (_wasBusy && !isBusy) { try { JarvisSfx.playDoneMelody(); } catch (_) {} travelLight("CHECKER", "MEMORY_AGENT", "return"); } stopBtn.hidden = !isBusy; sendBtn.hidden = false; // send stays visible: mid-task steering goes through it too
          // While busy the mic STAYS on (unless OMNI is speaking) so Sir can
          // steer mid-task by voice; when idle, resume listening as before.
          if (isBusy) { if (!isSpeakingAudio && continuousMicMode) scheduleMicRestart(250); }
          else { if (pendingStartupSpeechText) unlockAudioEngine(); if (floatLive && !lastLiveText) floatLive.textContent = "Standby"; if (!isSpeakingAudio) scheduleMicRestart(220); }
        } else if (ev === "chat_audio") {
          pendingVoice.delete(d.id);
          if (d.audio_id) {
            const queueIt = String(d.id || "").startsWith("step-") || speechQueueBusy || speechQueue.length > 0;
            if (!speechText) { if (queueIt) enqueueSpeech(d.audio_id); else playCachedAudio(d.audio_id); }
            else setTimeout(() => { if (!playedAudioIds.has(d.audio_id)) { if (queueIt) enqueueSpeech(d.audio_id); else playCachedAudio(d.audio_id); } }, 900);
          }
        } else if (ev === "chat") {
          seenChat.add(chatKey(d));
          if (d.audio_pending) pendingVoice.add(d.id);
          if (d.role === "omni") {
            // Text appears the instant it exists; the voice starts right behind it
            // (generated in parallel on the server), so text and speech stay in sync.
            appendChat(d.role, d.text, d.t);
            if (d.audio_id && !isVoiceMuted) { if (speechQueueBusy || speechQueue.length) enqueueSpeech(d.audio_id); else playCachedAudio(d.audio_id); }
            else {
              if (!d.audio_pending && !isVoiceMuted) JarvisSfx.playVoiceComm();
              if (!d.audio_pending && !isBusy) scheduleMicRestart(200);
            }
          } else { appendChat(d.role, d.text, d.t); }
        } else if (ev === "log") { appendLog(d, true); }
        else if (ev === "squad") { renderSquad(d.squad); }
        else if (ev === "blueprint") { renderBlueprint(d.blueprint, d.queue); archOnBlueprint(d.blueprint); }
        else if (ev === "queue") { renderQueue(d.queue); }
        else if (ev === "live") { renderLive(d); }
        else if (ev === "steer") {
          if (d.text) showToast(d.text);
          if (floatLive && d.text) floatLive.textContent = "▶ " + d.text;
        }
        else if (ev === "ask_user") { showAskUser(d); gatherMeeting(d.question); }
        else if (ev === "ask_done") { if (input) input.placeholder = "Command OMNI PC (মুখে বলুন বা লিখুন)..."; clearMeeting(); }
        else if (ev === "approval") { showApproval(d); }
        else if (ev === "approval_done") { approveOverlay.hidden = true; if (!isBusy && !isSpeakingAudio) scheduleMicRestart(200); }
        else if (ev === "startup_settings") { syncStartupSettings(d); }
        else if (ev === "startup_brief") { renderStartupBrief(d, { speak: true }); }
        else if (ev === "agent_activity") { archOnAgentActivity(d); }
        else if (ev === "need_key") { if (!isRemote) openSettingModal(); }
      } catch (_) {}
    };
    eventSource.onerror = () => { if (eventSource) eventSource.close(); setTimeout(connectStream, 2500); };
  }

  async function pollTelemetry() {
    if (!token) return;
    try {
      const res = await fetch("/api/telemetry", { headers: getHeaders(false) });
      if (!res.ok) return;
      const t = await res.json();
      document.querySelector("#r-cpu b").textContent = Math.round(t.cpu) + "%";
      document.querySelector("#r-ram b").textContent = Math.round(t.ram.percent) + "%";
      document.querySelector("#r-disk b").textContent = Math.round(t.disk.percent) + "%";
      if (t.battery) { document.querySelector("#r-bat b").textContent = t.battery.percent + "%"; if (battText) battText.textContent = `${t.battery.percent}%`; }
      else { document.querySelector("#r-bat b").textContent = "AC"; if (battText) battText.textContent = "AC"; }
      document.getElementById("meta").textContent = `${t.host} • RAM ${t.ram.used_gb.toFixed(1)}/${t.ram.total_gb.toFixed(1)} GB`;
    } catch (_) {}
  }

  async function syncStateIncremental() {
    if (!token) return;
    try {
      const res = await fetch("/api/state", { headers: getHeaders(false) });
      if (!res.ok) return;
      const snap = await res.json();
      const newBusy = Boolean(snap.busy);
      if (newBusy !== isBusy) { isBusy = newBusy; stopBtn.hidden = !isBusy; sendBtn.hidden = false; }
      if (snap.squad) renderSquad(snap.squad);
      if (snap.blueprint) renderBlueprint(snap.blueprint, snap.work_queue);
      try { archApplySnapshot(snap); } catch (_) {}
      if (snap.live_activity) renderLive(snap.live_activity);
      if (snap.startup_brief) renderStartupBrief(snap.startup_brief, { speak: false });
      if (Array.isArray(snap.chat)) {
        snap.chat.forEach((c) => {
          if (!seenChat.has(chatKey(c))) {
            seenChat.add(chatKey(c)); appendChat(c.role, c.text, c.t);
            if (c.tts_attempted && !c.audio_id) pendingVoice.add(c.id);
          }
          if (c.audio_id && pendingVoice.delete(c.id)) playCachedAudio(c.audio_id);
        });
      }
    } catch (_) {}
  }

  async function loadState() {
    await ensureToken();
    if (isRemote && !token) { pinOverlay.hidden = false; if (pinLoginInput) pinLoginInput.focus(); renderModes(null, "ASSISTANT"); return false; }
    try {
      const res = await fetch("/api/state", { headers: getHeaders(false) });
      if (res.status === 401 && isRemote) { localStorage.removeItem("omni_remote_token"); token = ""; pinOverlay.hidden = false; return false; }
      if (!res.ok) { renderModes(null, "ASSISTANT"); return false; }
      const snap = await res.json();
      if (!isRemote && !snap.has_key) openSettingModal();
      if (snap.tts_model) currentTtsModel = snap.tts_model;
      if (snap.tts_voice) { currentTtsVoice = snap.tts_voice; if (voiceBadge) voiceBadge.textContent = `🎙️ ${currentTtsVoice}`; }
      if (snap.persona_gender) syncAvatarToPersona(snap.persona_gender);
      if (snap.startup_settings) syncStartupSettings(snap.startup_settings);
      if (snap.startup_brief) renderStartupBrief(snap.startup_brief, { speak: true });

      isBusy = Boolean(snap.busy);
      pill.className = `pill ${snap.visual || "WAKE"}`; pillText.textContent = snap.note || "Standby";
      stopBtn.hidden = !isBusy; sendBtn.hidden = false; // send stays visible: mid-task steering goes through it too
      renderModes(snap.modes, snap.mode); renderSquad(snap.squad);
      if (snap.blueprint) renderBlueprint(snap.blueprint, snap.work_queue);
      try { archApplySnapshot(snap); } catch (_) {}
      if (snap.live_activity) renderLive(snap.live_activity);
      if (snap.ask_pending && snap.ask_pending.question) showAskUser(snap.ask_pending);

      chat.innerHTML = ""; renderedKeys.length = 0;
      if (snap.chat && snap.chat.length > 0) {
        snap.chat.forEach((c) => { seenChat.add(chatKey(c)); if (c.audio_id) playedAudioIds.add(c.audio_id); appendCallChat(c.role, c.text, c.t); });
      } else if (chatEmpty) { chat.appendChild(chatEmpty); }

      logContainer.innerHTML = "";
      if (snap.logs && snap.logs.length > 0) snap.logs.forEach((l) => appendLog(l, false));
      if (snap.approvals && snap.approvals.length > 0) showApproval(snap.approvals[0]);
      return true;
    } catch (_) { renderModes(null, "ASSISTANT"); return false; }
  }

  function appendCallChat(role, text, timeStr) {
    const clean = String(text || "").trim();
    if (!clean) return;
    updateTranscriptBox(role, clean);
    if (chatEmpty && chatEmpty.parentElement) chatEmpty.remove();
    const div = document.createElement("div"); div.className = `msg ${role}`;
    div.innerHTML = `<div>${escapeHtml(clean)}</div><time>${timeStr || new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}</time>`;
    chat.appendChild(div); chat.scrollTop = chat.scrollHeight;
  }

  async function init() {
    initOrb(); resizeOrb(); renderOrb(); updateMicUi(); renderModes(null, "ASSISTANT");
    const params = new URLSearchParams(window.location.search);
    const pairPin = params.get("pair");
    if (pairPin) {
      try { params.delete("pair"); const q = params.toString(); window.history.replaceState({}, "", window.location.pathname + (q ? "?" + q : "")); } catch (_) {}
      await pairWithPin(pairPin);
    }
    const ok = await loadState();
    if (ok) { await fetchVoicesCatalog(); connectStream(); setTimeout(() => { try { JarvisSfx.playStartupHumm(); } catch (_) {} }, 350); }
    pollTelemetry();
    setInterval(pollTelemetry, 3500);
    setInterval(() => { if (token && (isRemote || isBusy)) syncStateIncremental(); }, 1500);
  }

  init();
})();
