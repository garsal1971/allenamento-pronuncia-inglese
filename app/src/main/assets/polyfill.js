/* Native speech bridge polyfill — Allenamento Pronuncia Inglese (Android app).
 *
 * This script runs ONLY inside the Android app, where window.AndroidSpeech
 * (the Java @JavascriptInterface bridge in MainActivity) exists. In a normal
 * browser it does nothing, so the page keeps its original Web Speech APIs.
 *
 * Why it exists: Android's System WebView does not provide a working
 * speechSynthesis (Chromium disables it in WebView), and speech recognition
 * only works if the host app grants the microphone. The polyfill replaces
 * both APIs with the same interface, backed by Android TextToSpeech and
 * Android SpeechRecognizer, so the page's code needs no changes.
 */
(function () {
  if (!window.AndroidSpeech) return;
  var bridge = window.AndroidSpeech;

  /* ---------- speechSynthesis -> Android TextToSpeech ---------- */
  var ttsVoices = [
    { lang: 'en-US', name: 'English (United States)', default: true, localService: true },
    { lang: 'en-GB', name: 'English (United Kingdom)', default: false, localService: true }
  ];
  var ttsNextId = 0, ttsMap = {};

  function NativeUtterance(text) {
    this.text = text || '';
    this.lang = '';
    this.rate = 1;
    this.pitch = 1;
    this.voice = null;
    this.volume = 1;
    this.onstart = null;
    this.onend = null;
    this.onerror = null;
  }

  var synth = {
    speaking: false,
    paused: false,
    pending: false,
    getVoices: function () { return ttsVoices.slice(); },
    speak: function (u) {
      var id = ++ttsNextId;
      ttsMap[id] = u;
      synth.speaking = true;
      try { if (u.onstart) u.onstart(); } catch (e) {}
      bridge.ttsSpeak(String(u.text || ''), String(u.lang || 'en-US'),
        Number(u.rate || 1), id);
    },
    cancel: function () {
      synth.speaking = false;
      try { bridge.ttsStop(); } catch (e) {}
    },
    pause: function () {},
    resume: function () {},
    onvoiceschanged: null
  };

  window.__ttsDone = function (id) {
    var u = ttsMap[id]; delete ttsMap[id];
    synth.speaking = false;
    if (u && u.onend) { try { u.onend(); } catch (e) {} }
  };
  window.__ttsError = function (id) {
    var u = ttsMap[id]; delete ttsMap[id];
    synth.speaking = false;
    if (u && u.onerror) { try { u.onerror({ error: 'synthesis-failed' }); } catch (e) {} }
  };

  /* ---------- SpeechRecognition -> Android SpeechRecognizer ---------- */
  var recNextId = 0, recMap = {};

  function makeResultEvent(alts, isFinal) {
    var res = [];
    for (var i = 0; i < alts.length; i++) {
      res.push({ transcript: alts[i], confidence: isFinal ? 0.9 : 0.5 });
    }
    res.isFinal = !!isFinal;
    return { resultIndex: 0, results: [res] };
  }

  function NativeRecognition() {
    this.lang = 'en-US';
    this.continuous = false;
    this.interimResults = false;
    this.maxAlternatives = 5;
    this.onresult = null;
    this.onerror = null;
    this.onend = null;
    this.onstart = null;
    this.onaudiostart = null;
    this.onaudioend = null;
    this._id = ++recNextId;
    recMap[this._id] = this;
    this._final = null;
  }
  NativeRecognition.prototype.start = function () {
    var self = this;
    self._final = null;
    try { if (self.onstart) self.onstart(); } catch (e) {}
    bridge.recStart(String(self.lang || 'en-US'), self._id);
  };
  NativeRecognition.prototype.stop = function () {
    try { bridge.recStop(); } catch (e) {}
  };
  NativeRecognition.prototype.abort = function () {
    try { bridge.recAbort(); } catch (e) {}
  };

  window.__recPartial = function (id, alts) {
    var r = recMap[id];
    if (r && r.onresult) { try { r.onresult(makeResultEvent(alts || [], false)); } catch (e) {} }
  };
  window.__recFinal = function (id, alts) {
    var r = recMap[id];
    if (!r) return;
    r._final = alts || [];
    if (r.onresult) { try { r.onresult(makeResultEvent(r._final, true)); } catch (e) {} }
    if (r.onend) { try { r.onend(); } catch (e) {} }
  };
  window.__recError = function (id, err) {
    var r = recMap[id];
    if (!r) return;
    if (r.onerror) { try { r.onerror({ error: String(err || 'unknown') }); } catch (e) {} }
    if (r.onend) { try { r.onend(); } catch (e) {} }
  };
  window.__recEnd = function (id) {
    var r = recMap[id];
    if (r && r.onend) { try { r.onend(); } catch (e) {} }
  };

  /* Install, shadowing the WebView's missing globals. */
  function install(name, value) {
    try {
      Object.defineProperty(window, name,
        { value: value, configurable: true, writable: true });
    } catch (e) {
      try { window[name] = value; } catch (e2) {}
    }
  }
  install('SpeechSynthesisUtterance', NativeUtterance);
  install('speechSynthesis', synth);
  install('SpeechRecognition', NativeRecognition);
  install('webkitSpeechRecognition', NativeRecognition);
})();
