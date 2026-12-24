/* window.speechSynthesis, which Android's web view lacks, spoken by the phone's own voices (Speech.kt). */
(() => {
  const phone = window.HomeStackSpeech;
  if (!phone || window.speechSynthesis) return;

  const saying = new Map();
  let last = 0;

  class Synthesis extends EventTarget {
    paused = false;
    pending = false;
    get speaking() { return saying.size > 0; }
    getVoices() { return JSON.parse(phone.voices()); }
    speak(utterance) {
      const id = String(++last);
      saying.set(id, utterance);
      phone.speak(id, utterance.text, utterance.voice?.voiceURI ?? '', utterance.lang, utterance.rate);
    }
    cancel() {
      const cut = [...saying.values()];
      saying.clear();
      phone.cancel();
      cut.forEach((utterance) => utterance.onerror?.({ error: 'canceled' }));
    }
  }

  const synthesis = new Synthesis();
  window.addEventListener('homestack-speech', ({ detail: { type, id, ...event } }) => {
    if (type === 'voiceschanged') return synthesis.dispatchEvent(new Event(type));
    const utterance = saying.get(id);
    if (!utterance) return;
    if (type === 'end' || type === 'error') saying.delete(id);
    utterance[`on${type}`]?.(event);
  });

  Object.defineProperty(window, 'speechSynthesis', { value: synthesis });
  window.SpeechSynthesisUtterance = class {
    constructor(text = '') { Object.assign(this, { text, lang: '', voice: null, rate: 1 }); }
  };
})();
