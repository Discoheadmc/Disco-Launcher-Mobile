# ROADMAP — Disco Launcher Mobile

Açık konuşmalı yol haritası. Her aşamanın neyi doğruladığı ve neyin eksik
olduğu aşağıda.

## ✅ Aşama 0 — İskelet ve yönetim (0.1.0)

- [x] Kotlin + Jetpack Compose uygulaması, Prism-minimal koyu tema, 8 vurgu rengi
- [x] Çevrimdışı hesaplar (vanilla uyumlu offline UUID)
- [x] Microsoft hesapları: device code → XBL → XSTS → Minecraft profile
- [x] Vanilla kurulum: client jar, kütüphaneler (rule filtreli), asset index + nesneler
- [x] Instance yönetimi, sunucu adresi/RAM ayarları
- [x] Modrinth mağaza: arama + .mrpack kurulumu (downloads + overrides)
- [x] Runtime yönetici: .zip/.tar.xz JRE paketleri (Pojav openjdk kataloğu, `bin/java`)
- [x] JVM komut zinciri + process başlatma + canlı günlük
- [x] Arka plan indirmeleri (DownloadManager + ön plan servisi + wake lock + bildirim + durdur)
- [x] GitHub Actions CI (debug APK artifact)

## ✅ Aşama A — Disco Glass yeniden tasarım (0.2.0)

- [x] **Yatay öncelikli kabuk**: sol sidebar (marka, navigasyon, hesap çipi) + üst bar (sayfa başlığı, indirme çipi, hesap çipi, saat)
- [x] Dikey/dar ekranlar için alt navigasyon çubuğu (uyarlanabilir)
- [x] **Cam bileşen kütüphanesi** (`ui/components/Glass.kt`): DiscoBackground (degrade + ışıma), `Modifier.glass`, GlassCard, GradientButton, GlassButton, GlassChip, Eyebrow, SectionTitle
- [x] Disco paleti korunarak yeni tema (`#7C8CF8` / `#A5B4FC` / `#C4B5FD`), Material3 renk şeması
- [x] **Ana Sayfa**: hero kartı (karşılama + "Minecraft Java" degrade başlık + hızlı eylemler), "Minecraft Sürümü" kartı (en son kararlı sürüm, tek tuşla indir), indirme paneli, "Sürümleriniz" ızgarası (hızlı başlat ▶), Hesap + Runtime kartı
- [x] **Sürümler**: Kararlı / Snapshot / Tümü filtreleri, arka plan indirme durumu
- [x] **İndir**: Modrinth keşfi, ikonlu cam kartlar, arama
- [x] **Hesaplar / Runtime / Ayarlar** yeni görünümle
- [x] GPL-3.0 lisansı + NOTICE atıfları (Zalith Launcher 2, PojavLauncher, LWJGL)
- [x] Mojang manifest önbelleği (10 dk) — ekranlar/diyaloglar gereksiz istek atmaz

## 🚧 Aşama B — Oyunu gerçekten çalıştırmak (0.3.x)

Hedef: 1.16+ vanilla'nın Android'de açılıp ana menüyü göstermesi.

**Neden mevcut yaklaşım yetmiyor:** vanilla LWJGL jar'ları masaüstü Linux
kütüphaneleri içerir; Android'de LWJGL'nin Android derlemesi + EGL/SDL köprüsü
+ input köprüsü + JNI ile JVM başlatma gerekir. Bu nedenle runtime,
**GPL-3.0** lisanslı Zalith Launcher 2 / PojavLauncher C katmanından türetilecek.

- [x] **JNI katmanı projeye dahil ve NDK ile derleniyor**: Zalith/Pojav `jni/` kaynakları (`jre_launcher`, `egl_bridge`,
      `input_bridge_v3`, `sdl_hook`, `awt_bridge`, ctxbridges, jsound, flite…) → `libpojavexec.so`, `libexithook.so`,
      `libpojavexec_awt.so`, `libdriver_helper.so`, `libvulkan_check.so`, `liblinkerhook.so`, `libjsound.so`, `libbytehook.so`
      (paket adı `com_discocock_launcher`'a uyarlandı, NDK 27 + bytehook prefab)
- [x] Java köprü sınıfları (`ZLBridge`, `LoggerBridge`, `ZLNativeInvoker`, `SdlBridge`, `VulkanChecker`, `FliteTts`,
      `CriticalNativeTest`, `VMLauncher`) + Dalvik tarafı `org.lwjgl.glfw.CallbackBridge` shim'i (9 input native'i)
- [x] LWJGL-Android: Zalith LWJGL 3.3.3 fork jar'ları + native AAR'ları (lwjgl natives, SDL, openal) + gl4es/ANGLE/OSMesa jniLibs
- [x] Runtime bileşenleri: gömülü JRE 17 + JRE 21 (Zalith repack), caciocavallo 17, JNA; stub `libawt_xawt.so`/`libjsound.so`
      JRE lib klasörüne kopyalanıyor
- [x] Yeni başlatma akışı: `EngineLauncher` (env + `dlopen` zinciri + JVM/oyun argümanları + `VMLauncher.launchJVM`),
      `GameActivity` ayrı `:game` sürecinde (TextureView surface → EGL köprüsü), `LoggerBridge` ile canlı JVM logu
- [x] **1.20.4 vanilla telefonda açıldı** (Galaxy A57, Android 17): ses motoru, atlas'lar, render thread çalışıyor
- [x] `LD_LIBRARY_PATH` tuzağı: env değişkenine JRE lib dizinleri konmuyor (OpenJDK `RequiresSetenv` re-exec'i engellendi);
      linker yolu `android_update_LD_LIBRARY_PATH` ile veriliyor
- [x] Paralel sürüm indirme (8 eşzamanlı, hash tekilleştirmeli, kaldığı yerden devam)
- [x] **Dokunmatik kontroller + oyun içi HUD**: sanal joystick (W/A/S/D), aksiyon tuşları (Zıpla, Eğil, Kaz = sol tık,
      Kullan = sağ tık, Env = E), **Dokunmatik: Fare ↔ Bakış** modları, sohbet diyaloğu (T + karakter olayları), FPS,
      oyun menüsü (devam, kontrolleri gizle/göster, mod değiştir, sohbet, oyundan çık)
- [x] **Renderer seçimi** (Ayarlar → Oyun Renderer'ı): GL4ES (varsayılan, A57'de ~55 FPS), Krypton (NG-GL4ES),
      MobileGlues — son ikisi açılıyor ancak A57'de ~1-2 FPS (deneysel)
- [x] **Fiziksel klavye + gamepad** (`HardwareKeymap`/`HardwareInput`): Android→GLFW tuş eşlemesi, karakter olayları,
      gamepad (A=Zıpla, B=Env, X=Kaz, Y=Kullan, R1=Eğil, START=Esc, SELECT=Tab, D-pad, sol analog=WASD, sağ analog=imleç)
- [x] **Java 21 doğrulandı**: 1.21.1 cihazda açıldı (jre-21). Bu sırada bulunan ve düzeltilen hata: classpath paylaşılan
      `libraries/` klasörünün tamamından kuruluyordu (eski DataFixerUpper yenisini gölgeliyordu) → artık `disco-version.json`
      içindeki sürüme özel `libraries` listesi kullanılıyor; eski kurulumlar açılışta otomatik yenileniyor
- [x] **Fabric yükleyici** (`FabricInstaller`): meta.fabricmc.net'ten loader + profil, Maven kütüphaneleri, `inheritsFrom`
      profili, oluşturma diyaloğunda "Fabric yükleyici" anahtarı; 1.20.4 + Fabric Loader 0.20.1 cihazda açıldı (FPS 57)
- [x] **Fabric API + mod yönetimi** (Aşama C'de tamamlandı: `ModsManager`, `ModsDialog`)
- [x] **Forge / NeoForge kurulumu** (`ForgeInstaller`): resmi installer jar'ı gömülü JRE ile headless (`--installClient`)
      çalıştırılıyor, profil JSON'u (`libraries`, `arguments.jvm/game`) parse edilip `disco-version.json`'a yazılıyor;
      **Forge 1.20.4 (49.2.13) cihazda kuruldu ve açıldı (FPS 46, ModLauncher/forge_client)**; NeoForge aynı kod yolu
      (1.20.2/1.20.4/1.20.6/1.21.x) — cihazda ayrıca denenmedi
- [x] **targetSdk 34 + 16 KB hizalama**: `targetSdk = 34`, `allowNativeHeapPointerTagging="false"` (OpenJDK JVM'i için
      gerekli), FGS `dataSync` izni + explicit tür, Android 13+ bildirim izni; kendi 12 NDK modülümüz
      `-Wl,-z,max-page-size=16384` ile **0x4000** hizalı, `zipalign -P 16` doğrulandı; prebuilt AAR/JRE asset'leri
      henüz 4 KB (yeniden derlenmeli)
- [x] **W^X / exec çözümü (targetSdk 29+)**: JRE'nin `bin/java` ve `lib/jspawnhelper` ikilileri jniLibs'e executable
      kopya (`libdiscojava17/21/25.so`, `libdiscojspawn*.so`) olarak konup symlink ile bağlanıyor; alt JVM'lere
      `LD_PRELOAD=libdisconotag.so` (`mallopt` ile heap pointer tagging kapalı) veriliyor → Forge installer processor'ları
      cihazda çalıştı
- [x] 26.x (Java 25 + LWJGL 3.4.x/SDL3, 0.6.0): `org.libsdl.app.*` (SDL3/SDL2 AAR + SDLActivity/SDLSurface/SDLControllerManager),
      `SdlBridge`/`SdlKeycodes`/`SdlTextSender`, `CallbackBridge.notifyLauncher` SDL init, klavye/fare/metin yönlendirmesi,
      `spirv-cross-natives.aar`; **26.4.1 cihazda açıldı, 60 FPS** (atlaslar/ses/klavye; `F2` ekran görüntüsü doğrulandı)
- [x] **Sanal fare (0.6.0)**: HUD `IME` düğmesi sanal fareyi açar/kapatır — ekranda görünür ok imleci, dokunma = sol tık,
      sürükleme = imleç hareketi; uzun basış = sohbet. `GUI` düğmesi dokunmatik kontrolleri gösterir/gizler (uzun basış = menü).
      SDL (26.x) yolunda mutlak hareket `ACTION_HOVER_MOVE` ile gönderiliyor ve ilk kareden sonra SDL'ye gerçek pencere
      boyutu (`SDL_EVENT_WINDOW_RESIZED`) itilerek MC'nin mantıksal pencere boyutu (854×480) düzeltildi — 26.4.1'de tıklama
      ve menü geçişi doğrulandı; GLFW yolunda (1.20.4/1.21.1) tıklama/sürükleme doğrulandı. Oyun içi bakış (grabbed) artık
      göreli hareket (`sendCursorDelta`) kullanıyor.

## ⏳ Aşama C — Masaüstü ile parite (0.4.x)

- [x] Fabric yükleyici kurulumu (Aşama B'de tamamlandı — `inheritsFrom` zinciri, oluşturma diyaloğu)
- [x] **Mod yönetimi** (`ModsManager` + `ModsDialog`, iki panelli): Fabric API tek tuşla indirme, Modrinth mod arama
      (`searchMods`, sürüm + fabric filtreli) ve kurma, cihazdan `.jar` ekleme (SAF), aç/kapat (`.jar` ↔ `.jar.disabled`),
      silme; Fabric instance'ında 1.20.4 + Fabric API 0.97.3 + Lithium ile cihazda açıldı (FPS 51)
- [x] **CurseForge desteği** (`CurseForgeApi`): kullanıcının kendi API anahtarı (Ayarlar → CurseForge API anahtarı),
      ModsDialog'da Modrinth/CurseForge kaynak seçici, sürüm+loader filtreli arama ve dosya indirme
      (`downloadUrl` null ise forgecdn yedeği); anahtar yoksa yönlendirici mesaj gösterilir
- [x] **Forge / NeoForge kurulumu** (Forge 1.20.4 cihazda kuruldu ve açıldı; oluşturma diyaloğunda
      Yok / Fabric / Forge / NeoForge seçimi)
- [x] **Kaplama & pelerin yönetimi** (`SkinsRepository` + loopback `SkinServer` + `SkinManagerDialog`): çevrimdışı hesap
      için PNG kaplama/pelerin, Slim model; oyun JVM'ine `-Dminecraft.api.env=custom` + `session.host=127.0.0.1:<port>`
      verilir, `/publickeys`, `/session/minecraft/profile/<uuid>`, `/skin|cape/<uuid>.png` sunulur; cihazda authlib'in
      profil isteği doğrulandı (oyun açılıyor, FPS 56)
- [x] **instance dışa/içe aktarma** (`InstanceTransfer`): zip arşivi (`disco-instance.json` + instance klasörü, `logs`/`crash-reports`
      hariç), dışa aktarma SAF `CreateDocument` ile, içe aktarma `OpenDocument` + zip-slip koruması; cihazda doğrulandı
      (dışa aktar → içe aktar → iki modlu Fabric instance açıldı)
- [x] **Yeni oyun içi HUD (Cryogenic tarzı, 0.5.1)**: üst-sol tuş ızgarası (Esc/F3/F5, Tab/T/IME, Ctrl/Alt — koyu yarı saydam
      yuvarlatılmış tuşlar, basılı geri bildirimi), büyük koyu joystick + açık gri top, iki sütunlu PRI/SEC paneli (□/■,
      sol/sağ tık), sağ altta E + Zıpla/Eğil, sağ üstte mavi kenarlıklı `FPS: n` çipi + GUI düğmesi (fare/bakış modu; uzun
      basış = launcher menüsü, kontroller gizliyken de görünür; Esc uzun basış = menü); cihazda ekran görüntüsüyle doğrulandı
- [x] **3D skin görüntüleyici (0.5.1)** (`ui/components/SkinPreview3D.kt`): GLSurfaceView + OpenGL ES 2.0 ile gerçek 3D
      blok karakter (head/body/arm/leg/cape; klasik + slim UV, 64×32 legacy dönüşümü, varsayılan prosedürel Steve dokusu,
      piksel filtreli, şeffaf arka plan, sürükleyerek döndürme + otomatik dönüş + çift dokunma sıfırlama); `SkinManagerDialog`
      iki panelli — solda degrade/ışımalı 3D kart (isim, Çevrimdışı rozeti, UUID/Model kutuları), sağda kaplama/pelerin/Slim
      kontrolleri; cihazda ekran görüntüsüyle doğrulandı
- [x] **i18n** (`util/Localization.kt`): Türkçe + İngilizce, `Loc.t(tr, en)` + kalıcı dil (Sistem/Türkçe/English, Ayarlar →
      Dil ve üst barda hızlı TR/EN düğmesi); kabuk, tüm ekranlar/diyaloglar ve oyun içi HUD çevrildi (backend hata/progress
      metinleri Türkçe kaldı)

## Bilinen sınırlar (0.6.0)

- Dokunmatik kontroller temel seviyede (sabit joystick + tuşlar); düzenleyici yok. Klavye ve gamepad destekleniyor.
- Mod yönetimi Fabric ve Forge/NeoForge instance'larında; CurseForge için kullanıcının kendi API anahtarı gerekir
  (bazı modlarda `allowModDistribution=false` → indirme başarısız olabilir).
- NeoForge kurulumu aynı `ForgeInstaller` kod yolunu kullanır; cihazda yalnız Forge 1.20.4 doğrulandı.
- 26.x (ör. 26.4.1) **Java 25 + LWJGL 3.4.x (SDL3)** ister: JRE 25/LWJGL 3.4.1/JNA 5.19.1 gömülü, SDL3 host katmanı
  eklendi; 26.4.1 cihazda 60 FPS açılıyor. Zip kök girdisi (`./`) kontrolü sıkılaştırılan arşiv doğrulamasında düzeltildi.
- **≤1.21.1 (GLFW/EGL yolu) bu Samsung cihazda 1–2 FPS**: simpleperf + Java stack örneklemesi, `TextureAtlas.cycleAnimationFrames()`
  içindeki `glTexSubImage2D` çağrılarının satıcı sürücüsünde (`libGLESv2_samsung.so`) ~0.5 sn/frame harcadığını gösterdi;
  GL4ES, Krypton ve MobileGlues üçünde de aynı. 26.4.1 (SDL yolu) bu yükten etkilenmiyor. Tarayıcı/sürücü tarafı bir
  performans sorunu; ileride animasyonlu atlas güncellemelerini azaltan bir yol (ör. doku atlası güncelleme sıklığı) gerekebilir.
- 1.20.5+ sürümleri Java 21 ister; gömülü `jre-21` ile 1.21.1 cihazda açıldı (FPS sorunu yukarıdaki gibi).
- Dışa aktarma yalnızca instance klasörünü (`saves`, `mods`, `config`…) taşır; sürüm kütüphaneleri/JRE hedef cihazda ayrıca kurulur.
- Renderer'lar: GL4ES varsayılan; Krypton (NG-GL4ES) ve MobileGlues açılıyor. 26.4.1'de Krypton ile 60 FPS doğrulandı.
- `targetSdk` 34: `android:allowNativeHeapPointerTagging="false"` JVM için zorunlu (aksi halde OpenJDK `Pointer tag ...
  truncated` ile çöker); `exec` gerektiren yardımcılar jniLibs'e executable kopyalanır (`libdiscojava*`/`libdiscojspawn*`)
  ve symlink'lenir; alt JVM'lere `LD_PRELOAD=libdisconotag.so` verilir.
- 16 KB sayfa hizalama: kendi 12 NDK modülümüz 0x4000 hizalı; JRE tarbalları, LWJGL native'leri, NG-GL4ES/MobileGlues/
  SDL/SimpleFPEWrapper AAR'ları, bytehook ve bazı jniLibs hâlâ 4 KB → 16 KB sayfalı cihazlar için yeniden derlenmeli.
- Kaplama/pelerin yalnız çevrimdışı hesaplar için (Microsoft hesaplarında Mojang oturumu korunur) ve oyun açılışında okunur;
  oyun içi görünüm bu turda görsel olarak doğrulanmadı (authlib profil isteği doğrulandı).
- JRE 17/21/25 + LWJGL 3.3.3/3.4.1 bileşenleri APK'ya gömülüdür (APK ~188 MB); ileride isteğe bağlı indirmeye taşınabilir.
- SHA1 doğrulaması atlanıyor (indirmeler boyut kontrolüyle).
- Microsoft client_id varsayılan boş — Ayarlar'dan girilmeli.
- i18n: arayüz TR/EN; backend (installer/indirme/auth) hata ve ilerleme metinleri Türkçe.
