<div align="center">

# Yomiko

### Read anything. Understand everything.

**Yomiko** is a free, open-source, AI-powered manga / manhwa / manhua / comic reader for Android.
A fork of [Nyora](https://github.com/Nyora-Manga/nyora-android) — itself a fork of [Kotatsu](https://github.com/KotatsuApp/Kotatsu) — built around universal source import and an AI that actually helps you read.

Author: **Lord8Mysteries**

[**Download the latest APK**](https://github.com/fikoudaniel30-spec/nyora-android/releases/latest)

</div>

---

## Features

### AI that does more than translate

- **Whole-page translation**, typeset back over the original art.
- **Chapter summaries** — get the plot, the characters and the cliffhanger in seconds.
- **Page explanations** — understand what happens, who speaks, and the emotional tone.
- **Chat about the story** — ask questions with the chapter as context.
- **Read aloud** — text-to-speech for every AI answer.
- **Bring your own AI** — any OpenAI-compatible endpoint: OpenAI, OpenRouter, Gemini (OpenAI-compatible), Ollama, LM Studio, vLLM, Groq. Set the base URL, key and model in **Settings → AI & translation**, then use **Test AI connection**.

### Universal sources

- **1100+ built-in sources** from the Nyora / Kotatsu data-driven engine.
- Native **Tachiyomi / Mihon / Keiyoushi** extension support.
- **Aniyomi / Dantotsu** extension packages.
- **In-app import**: Settings → Sources → **Install extension APK**, then **Rescan installed extensions**.
- Local CBZ / CBR / PDF, offline downloads, per-title reader settings.

### Free and open

- No ads, no tracking, no subscription, no account required to read.
- GPLv3. Built on Nyora and Kotatsu; all credits are in the About screen and below.

## Build

```bash
git clone https://github.com/fikoudaniel30-spec/nyora-android.git
cd nyora-android
.github/scripts/init-data-submodule.sh
./gradlew assembleDebug
```

GitHub Actions builds a debug APK on every push to `main` and publishes it as a release asset.

## Credits & License

Yomiko is built on the shoulders of **Nyora** (by Md Hasan Raza and contributors) and **Kotatsu**. Both are GPLv3; Yomiko remains GPLv3. See [LICENSE](LICENSE).

Yomiko hosts no content. It is a reader that talks to the sources you choose.
