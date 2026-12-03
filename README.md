<div align="center">

# Yomiko

### Read anything. Understand everything.

**Yomiko** is a free, open-source, AI-powered manga / manhwa / manhua / comic reader for Android.
It is a fork of [Nyora](https://github.com/Nyora-Manga/nyora-android) — itself a fork of [Kotatsu](https://github.com/KotatsuApp/Kotatsu) — rebuilt around two ideas: **universal source import** and an **AI that actually helps you read**.

Author: **Lord8Mysteries**

</div>

---

## Why Yomiko

- **Universal sources.** 1100+ built-in sources, plus native support for Tachiyomi / Mihon / Keiyoushi extensions and Aniyomi / Dantotsu extensions. Import your library from Kotatsu, Nyora, Tachiyomi, Mihon and Dantotsu.
- **AI that does more than translate.** Whole-page translation, page explanations, chapter summaries, a context-aware chat about the story, and text-to-speech.
- **Bring your own AI.** Any OpenAI-compatible endpoint: OpenAI, OpenRouter, Gemini (OpenAI-compatible), Ollama, LM Studio, vLLM, Groq, and more. Set the base URL, key and model in Settings.
- **Free forever.** No ads, no tracking, no subscription, no account required to read.
- **Yours.** Offline downloads, local CBZ / CBR / PDF, per-title reader settings, AMOLED, app-lock and incognito mode.

## Status

This is an early fork. The first builds focus on:

- Yomiko branding and a reproducible GitHub Actions APK build
- The AI assistant: translate, explain a page, summarize a chapter, chat about the story, read aloud
- Universal backup import: Kotatsu, Nyora, Tachiyomi / Mihon, Dantotsu / Aniyomi
- Keeping the existing Nyora strengths: 1100+ sources, Tachiyomi/Mihon extension compatibility, offline downloads, local files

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
