# Yordamchi quyon 🐰

**Yordamchi quyon** — Android uchun mustaqil, iloji boricha to‘liq **oflayn** ishlaydigan ovozli yordamchi ilova. Ekranda 3D animatsiyali quyoncha jonlanadi, o‘zbek tilida gapiradi, sizni tinglaydi va savollaringizga o‘zbekcha javob beradi. Ilova **hech qanday API kalitdan foydalanmaydi** va **INTERNET ruxsatiga ega emas**.

## Imkoniyatlar

- 🐰 **3D animatsiyali quyoncha** — OpenGL ES 3.0 da qo‘lda yozilgan protsedural renderer: ellipsoidlardan yig‘ilgan quyoncha, toon shading, tashqi kontur, porlab turuvchi yulduzchalar, yumshoq soya. Har xil kayfiyatlar: tinch (IDLE), tinglash (LISTENING), o‘ylash (THINKING), gapirish (SPEAKING) va xursandchilik (HAPPY — sakrab qo‘yadi). Quyonchaga bosish ham uni sakratadi.
- 🗣️ **O‘zbekcha ovoz (TTS)** — Android tizim «Matndan nutqqa» xizmatidan foydalanadi. Qurilmada mavjud bo‘lsa o‘zbekcha ovoz (avvalo oflayn/qurilma ichidagi ovoz) tanlanadi; bo‘lmasa ruscha yoki inglizcha zaxira ovoz ishlatiladi va bu haqda sozlamalarda ogohlantiriladi. Gapirish paytida quyonchaning og‘zi so‘zlash ritmida harakatlanadi.
- 🎙️ **Ovozli muloqot (STT)** — Android 12+ da avvalo **on-device** (oflayn) nutqni tanish xizmati sinaladi, u ishlamasa bir marta standart tizim xizmatiga o‘tiladi. Tinglash jarayonida matn real vaqtda ko‘rsatiladi.
- 🧠 **Oflayn «miya»** — internet talab qilmaydigan sof Kotlin qoidalar/kalit so‘zlar dvigateli:
  - salomlashish, tanishish, ismni eslab qolish («Mening ismim ...»);
  - matematika: misollar, foizlar, daraja, qavslar (`12 × 8 nechchi?`, `50 ning 10 foizi`);
  - soat va sana (o‘zbekcha so‘zlar bilan o‘qiladi);
  - hazillar, qiziqarli faktlar, qisqa ertaklar, she’rlar, motivatsiya;
  - «yana ayt» ko‘rinishidagi davomiy savollar;
  - ob-havo, yangiliklar yoki tarjima kabi oflayn imkonsiz so‘rovlarga halol javob.
- 💬 **Suhbat interfeysi** — matn kiritish, tezkor taklif tugmalari, yozuv effekti (typewriter), «Qayta eshitish», suhbat tarixi, sozlamalar (ovozli javoblarni yoqish/o‘chirish, ovozni sinash, TTS sozlamalarini ochish, tarixni tozalash).
- 🔒 **Maxfiylik** — ilovada `INTERNET` ruxsati yo‘q. Faqat `RECORD_AUDIO` (mikrofon) ruxsati so‘raladi. Suhbat tarixi va ism faqat qurilmada saqlanadi.

## Texnologiyalar

| Qism | Tanlov |
| --- | --- |
| Til | Kotlin 2.0.21 |
| UI | Jetpack Compose + Material 3 (BOM 2024.09.03) |
| 3D | OpenGL ES 3.0 (`GLSurfaceView`), qo‘lda yozilgan shaderlar |
| Ovoz | Android `TextToSpeech`, `SpeechRecognizer` |
| Arxitektura | `AndroidViewModel` + `StateFlow`, yengil qatlamlar |
| Build | AGP 8.7.3, Gradle 8.9, JDK 17 |
| SDK | `compileSdk 35`, `targetSdk 35`, `minSdk 26` (Android 8.0+) |
| Testlar | JUnit 4 (miya va sonlar uchun birlik testlari) |

Ilovada tashqi 3D dvigatel, model fayllari, teksturalar, kutubxona API’lari yoki tarmoq chaqiruvlari yo‘q.

## Oflayn ishlash haqida muhim ma’lumot

Ilovaning o‘zi (3D quyon, suhbat mantig‘i, yozuv, tarix) **to‘liq oflayn** ishlaydi. Ovoz va nutqni tanish esa telefoningizning tizim xizmatlariga bog‘liq:

- **Ovoz (TTS):** Android’da o‘zbekcha ovoz standart tarzda o‘rnatilgan bo‘lmasligi mumkin. Sozlamalar → «Matndan nutqqa» (TTS) bo‘limida o‘zbek tilini tanlang yoki qo‘shimcha ovoz paketini o‘rnating. Oflayn ovoz uchun qurilma ichidagi ovozni tanlang. Agar o‘zbekcha ovoz bo‘lmasa, quyon zaxira ovozda gapiradi, ammo yozma javoblar baribir o‘zbekcha bo‘ladi.
- **Nutqni tanish (STT):** Android 12+ qurilmalarda oflayn nutqni tanish mavjud bo‘lsa, ilova avvalo shundan foydalanadi. O‘zbek tili uchun oflayn paket o‘rnatilmagan bo‘lsa, tizim onlayn xizmatga murojaat qilishi mumkin — bu holda internet yo‘qligi sababli xatolik chiqadi va ilova sizga buni o‘zbekcha tushuntiradi hamda matn orqali yozishni taklif qiladi. Ilovaning o‘zida internet ruxsati yo‘q; tizim nutq xizmati alohida ilova sifatida ishlaydi.
- Mikrofon o‘rniga har doim matn orqali yozib savol berish mumkin — bu holda hech qanday tashqi xizmat kerak emas.

## Loyiha tuzilishi

```
app/src/main/java/uz/yordamchi/quyon/
├── MainActivity.kt          # Kirish nuqtasi (edge-to-edge, Compose)
├── MainViewModel.kt         # Suhbat holati, TTS/STT/animatsiya bog‘lash
├── brain/
│   ├── BunnyBrain.kt        # Oflayn o‘zbekcha dialog dvigateli
│   └── UzbekNumbers.kt      # Sonlarni o‘zbekcha so‘zlarga aylantirish
├── gl/
│   ├── BunnyController.kt   # Kayfiyat va sakrash uchun thread-safe ko‘prik
│   ├── BunnyGLView.kt       # GLSurfaceView o‘rami
│   └── BunnyRenderer.kt     # OpenGL ES 3.0 renderer + GLSL shaderlar
├── ui/
│   ├── Theme.kt             # Ranglar va Material 3 mavzusi
│   ├── HomeScreen.kt        # Asosiy ekran (quyon, pufak, kiritish, mikrofon)
│   └── Dialogs.kt           # Tarix va sozlamalar oynalari
└── voice/
    ├── SpeechEngine.kt      # TextToSpeech o‘rami, o‘zbek ovozi tanlash
    └── ListeningManager.kt  # SpeechRecognizer, on-device + zaxira rejim
```

## GitHub Actions orqali yig‘ish va APK olish

Har bir `main` ga push, pull request yoki qo‘lda ishga tushirishda `.github/workflows/android.yml` ish oqimi:

1. JDK 17 va Gradle’ni tayyorlaydi;
2. `./gradlew testDebugUnitTest` — birlik testlarini bajaradi;
3. `./gradlew assembleDebug assembleRelease` — debug va release APK’larni yig‘adi;
4. **Artifacts** bo‘limiga yuklaydi:
   - `yordamchi-quyon-debug-apk` → `app-debug.apk` (`.debug` qo‘shimchali, alohida o‘rnatiladi);
   - `yordamchi-quyon-release-apk` → `app-release.apk` (kichraytirilgan, imzolangan);
5. `v*` teglari uchun (`v1.0.0` kabi) ikkala APK’ni GitHub Release’ga biriktiradi.

**APK’ni yuklab olish:** GitHub’dagi repozitoriy → **Actions** → eng oxirgi muvaffaqiyatli ish → **Artifacts** → kerakli APK. Yoki **Releases** bo‘limidan `v1.0.0` relizidagi APK’ni to‘g‘ridan-to‘g‘ri yuklab oling.

### Mahalliy (kompyuterda) yig‘ish

```bash
git clone https://github.com/nurrbbk65-web/Yordamchi-ai.git
cd Yordamchi-ai
./gradlew testDebugUnitTest assembleDebug assembleRelease
# APK fayllar: app/build/outputs/apk/debug/ va app/build/outputs/apk/release/
```

Talablar: JDK 17 va Android SDK (platform 35, build-tools). Android Studio’da loyiha sifatida ochib ham yig‘ish mumkin.

### Imzolash haqida

Release APK hozircha CI’dagi standart debug kalit bilan imzolangan — shuning uchun uni to‘g‘ridan-to‘g‘ri o‘rnatish mumkin. Google Play’ga joylashdan oldin `app/build.gradle.kts` ichidagi `signingConfig` ni o‘z keystore’ingiz bilan almashtiring (keystore faylini repozitoriyga qo‘ymang).

## Sinovlar

```bash
./gradlew testDebugUnitTest
```

`BunnyBrainTest` va `UzbekNumbersTest` oflayn miyaning asosiy stsenariylarini (salomlashish, ism, matematika, vaqt/sana, hazil, fakt, ertak, she’r, motivatsiya, «yana») tekshiradi. Renderer va interfeys qurilmada/emulyatorda qo‘lda tekshiriladi.
