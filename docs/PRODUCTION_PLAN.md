# DocSnap: PDF Scanner & Merger — Technical Analysis & 4-Week Production Plan

> **Workspace:** `c:\Users\USER\Documents\DocSnap`
> **Target Package:** `com.apreesoarlDoc.docsnap` *(update before Gradle scaffold)*
> **Target SDKs:** `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`

---

## 1. Critical Audit of the Brief & Starter Code

1. **Gradle Dependency Correction:**
   - Replace `implementation("com.google.mlkit:document-scanner:16.0.0-beta1")` with the stable Play Services coordinate:
     ```kotlin
     implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
     ```
2. **Starter Code Fixes (`DocScannerScreen.kt`):**
   - Attach `.addOnFailureListener` to `scanner.getStartScanIntent(act)` (handles `< 1.7 GB` RAM `UNSUPPORTED` error, outdated Play Services, or offline uncached modules) with a graceful fallback.
   - Replace `context as? Activity` with a `Context.findActivity()` `ContextWrapper` unwrapper.
   - Request `RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF` (and `RESULT_FORMAT_JPEG` for 2-Sided ID Card mode) instead of `PDF`-only.
   - Persist `scanResult?.pdf?.uri` immediately into `filesDir/documents/` (plus Room metadata + thumbnail), since ML Kit URIs are ephemeral cache URIs.
3. **"100% Offline" Nuances:**
   - ML Kit downloads its scanner UI and ML models dynamically via Play Services on first run. Pre-warm via `ModuleInstall.getClient(context)` on onboarding/home launch, and handle uncached offline first-runs gracefully.
   - Rewarded Ads (AdMob) and Billing (RevenueCat) require network access. Cache Pro entitlements via RevenueCat and show clear offline states when ad gates are tapped without connectivity.
4. **PDF Engine Architecture (`PdfRenderer`/`PdfDocument` + `PdfBox-Android`):**
   - Native `PdfDocument` cannot merge PDF streams without rasterizing every page to bitmaps (destroying vector text and inflating file size) and has no built-in compression.
   - **Solution:** Add Apache 2.0-licensed `com.tom-roush:pdfbox-android:2.0.27.0` ($0 commercial fees) for **lossless merging** (`PDFMergerUtility`) and **vector-preserving signature stamping** (`PDPageContentStream`), while using `PdfRenderer` + scaled downsampling + JPEG recompression into `PdfDocument` for **PDF size compression** and **2-sided ID Card A4 layout**.
5. **Play Store Compliance & ASO:**
   - Title: `DocSnap: PDF Scanner & Merger` (29/30 chars).
   - Short Description: `Scan documents to PDF offline, merge PDFs, compress files & sign—no watermark.` (78/80 chars).
   - `targetSdk = 36` (Android 16) required for new Play Store submissions.
   - Data Safety & Privacy Policy must disclose AdMob/RevenueCat SDK telemetry while highlighting on-device document processing.

---

## 2. Architecture & Module Map

```text
app/src/main/java/com/apreesoarlDoc/docsnap/
├── DocSnapApp.kt                  # Init PDFBoxResourceLoader, RevenueCat, AdMob, ModuleInstall pre-warm
├── data/
│   ├── local/                     # Room DB (DocumentEntity, DocumentDao), DataStore (QuotaPrefs)
│   ├── repository/                # DocumentRepository, SignatureRepository
│   └── pdf/
│       ├── PdfMergeEngine.kt      # Lossless merge via PDFMergerUtility + password/corrupt checks
│       ├── PdfCompressEngine.kt   # Page-by-page PdfRenderer -> downsampled JPEG -> PdfDocument
│       ├── IdCardLayoutEngine.kt  # Front + Back JPEG -> single printable A4 PDF
│       └── PdfSignatureEngine.kt  # Transparent PNG signature stamping via PDPageContentStream
├── monetization/
│   ├── BillingManager.kt          # Ported from SnapClean (RevenueCat + Billing v7+)
│   ├── AdManager.kt               # Ported from SnapClean (AdMob Rewarded Ad preloading)
│   └── QuotaManager.kt            # 3/day free exports + +5 rewarded bonus + Pro unlock
└── ui/
    ├── home/                      # Library list, quick actions (Scan, ID Card, Merge, Sign)
    ├── scanner/                   # DocScannerScreen.kt + IdCardScanScreen.kt
    ├── viewer/                    # PdfPreviewScreen.kt + thumbnails + Share / Save to Downloads
    ├── tools/                     # MergeScreen.kt, CompressScreen.kt, SignCanvasScreen.kt
    └── paywall/                   # ProPaywallSheet.kt ($2.99/wk 3-day trial, $14.99/yr, $19.99 Lifetime)
```

---

## 3. 4-Week Execution Schedule

| Week | Focus | Key Deliverables & Exit Criteria |
| :--- | :--- | :--- |
| **Week 1** | **Scaffold, Monetization Port & ASO** | Gradle project (`minSdk 24`, `targetSdk 36`), `ModuleInstall` pre-warmer, `BillingManager.kt` & `AdManager.kt` ported from SnapClean, `QuotaManager`, Play Console app & RevenueCat/AdMob IDs configured, Privacy Policy hosted. |
| **Week 2** | **Core 4 MVP & PDF Engines** | Production `DocScannerScreen` + local Room library + `MediaStore` export; ID Card 2-sided A4 composer; `PdfBox-Android` lossless merger; DPI/JPEG compressor with target-size presets & OOM guardrails. |
| **Week 3** | **E-Signature, Paywall & QA** | Transparent Compose `Canvas` signature pad + drag/resize page overlay + vector-preserving stamp; Pro paywall & Rewarded Ad gates; low-RAM (2 GB), offline, encrypted PDF, and large-file QA pass. |
| **Week 4** | **Store Assets, Testing & Launch** | 6–8 screenshots (Screenshot #1: *"No Account Required • No Watermark • 100% Offline"*), feature graphic, signed `.aab` to Internal/Closed testing, vitals check, staged rollout (`20% -> 50% -> 100%`), In-App Review trigger after 2nd success. |
