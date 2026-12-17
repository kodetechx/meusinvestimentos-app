# Libraries beyond AndroidX / Kotlin standard (INV-R7)

| Library | Reason |
|---|---|
| net.zetetic:sqlcipher-android | Encrypts the Room database at rest with a Keystore-wrapped key (INV-BR-05). |
| com.squareup.okhttp3:okhttp | HTTP client with an interceptor for the host allow-list (INV-BR-06); no Retrofit needed. |
| com.squareup.okhttp3:mockwebserver (test) | Provider contract tests against recorded fixtures (INV-BR-65). |
| org.junit.jupiter (test, :domain) | JVM unit tests for the pure domain engine (§14.1). |
| Inter (font, SIL OFL) / Lucide (icons, ISC) | Design standard §11.1; licenses in app/src/main/res/raw. |

## Build notes
- compileSdk 37 (only android-37.0 installed here); targetSdk 36 as §5.4 requires.
- Compose BOM 2026.09.00 (Compose 1.12): newer BOMs need compileSdk 37.1.

## P6 (tests only)
- `androidx.compose.ui:ui-test-junit4` + `ui-test-manifest` (debug) — versions from the Compose BOM already in use. Needed for INV-T-P6-01 (chart semantics and "Ver como tabela") under Robolectric. Not shipped in release.
- Charts are drawn with Compose `Canvas`; no chart library was added.

## P7
- PDFs: `android.graphics.pdf.PdfDocument` (plataforma), sem biblioteca. Fonte Inter já incluída no app.
- Compartilhar: `androidx.core.content.FileProvider` (já vem com androidx.core), só a pasta `cache/exports`.
- Backup: `javax.crypto` (AES/GCM, PBKDF2WithHmacSHA256) da plataforma; JSON com kotlinx.serialization já usado no P3.

## Screenshots (INV-T-P6-02 / INV-T-62-01)
- Roborazzi 1.82.0 (somente `testImplementation`, não entra no APK). Roda no Robolectric, sem emulador.
- Referências aprovadas em `app/src/test/screenshots/`; `roborazzi.test.verify=true` em `gradle.properties` faz todo `gradlew test` comparar.
- Mudança visual aprovada: `gradlew :app:recordRoborazziDebug` e revisar as imagens novas antes de aceitar.
