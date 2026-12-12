// Functional test of the app's web flow (page + native bridge polyfill).
// Runs the real assets/index.html in jsdom with a fake AndroidSpeech bridge
// (standing in for MainActivity) and checks: TTS speaks and completes,
// "Ripeti tu" returns the spoken word, and the app scores it 100%.
// Usage:  node scripts/test-web-flow.js   (needs jsdom: npm install jsdom)
const fs = require('fs');
const path = require('path');
const { JSDOM } = require('jsdom');

const html = fs.readFileSync(
  path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'index.html'),
  'utf-8');

let failures = 0;
function check(name, ok, extra) {
  console.log((ok ? 'PASS' : 'FAIL') + '  ' + name + (extra ? '  (' + extra + ')' : ''));
  if (!ok) failures++;
}

const dom = new JSDOM(html, {
  url: 'file:///android_asset/index.html',
  runScripts: 'dangerously',
  pretendToBeVisual: true,
  beforeParse(window) {
    // Fake native bridge (what MainActivity.java provides on the phone).
    window.AndroidSpeech = {
      ttsSpeak(text, lang, rate, id) {
        setTimeout(() => window.__ttsDone(id), 5);
      },
      ttsStop() {},
      recStart(lang, id) {
        // "Hear" exactly the word currently on screen.
        const word = window.document.getElementById('word').textContent;
        setTimeout(() => window.__recFinal(id, [word]), 5);
      },
      recStop() {},
      recAbort() {},
    };
  },
});
const { window } = dom;
const { document } = window;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  await sleep(50);
  check('polyfill active: speechSynthesis defined', 'speechSynthesis' in window);
  check('polyfill active: SpeechRecognition defined',
    typeof window.SpeechRecognition === 'function');
  check('polyfill voices: en-US + en-GB',
    window.speechSynthesis.getVoices().map((v) => v.lang).join(',') === 'en-US,en-GB');

  const word = document.getElementById('word').textContent;
  check('a word is on screen', word.length > 1, word);

  // 1. Ascolta -> TTS speaks, onend moves to step 2.
  document.getElementById('listenBtn').click();
  await sleep(50);
  check('after Ascolta, step is "2 - Ora ripeti tu"',
    document.getElementById('stepLabel').textContent.indexOf('Ora ripeti tu') >= 0,
    document.getElementById('stepLabel').textContent);

  // 2. Ripeti tu -> fake recogniser returns the exact word -> 100%.
  document.getElementById('micBtn').click();
  await sleep(50);
  check('score is 100% for the exact word',
    document.getElementById('score').textContent === '100%',
    document.getElementById('score').textContent);
  check('verdict is Perfetto',
    document.getElementById('verdict').textContent.indexOf('Perfetto') === 0,
    document.getElementById('verdict').textContent);
  check('result panel shown',
    document.getElementById('result').classList.contains('show'));

  // 3. Next word advances.
  const before = document.getElementById('word').textContent;
  document.getElementById('nextBtn').click();
  await sleep(50);
  check('Avanti shows a different word',
    document.getElementById('word').textContent !== before,
    document.getElementById('word').textContent);

  console.log(failures === 0 ? '\nALL CHECKS PASSED' : `\n${failures} CHECK(S) FAILED`);
  process.exit(failures === 0 ? 0 : 1);
})().catch((e) => { console.error('ERROR', e); process.exit(2); });
