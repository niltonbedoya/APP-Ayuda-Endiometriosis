# ADR-0008: On-device report scan (`isLegible`) and gynecologist PDF

> **Superseded by [ADR-0009](adr-0009-wellness-positioning.md).** The report scan is removed, and the gynecologist PDF becomes "Exportar mis registros", in M2.

> **Applied (M2, 2026-11-29).** The scanner, ML Kit, Vision, the CAMERA permission, `NSCameraUsageDescription`, `ScanRules`, `ReportTitle`, `ReportRules` and their vectors are removed, and the `medical_report` table is dropped (Room schema 5, iOS step 5). The gynecologist PDF is replaced by "Exportar mis registros": a PDF and a CSV of the stored check-ins with no summary (`shared/export/ExportRules`, vector `export_columns.json`). The rest of this record is history.

> **Update (M1, 2026-11-29, [ADR-0009](adr-0009-wellness-positioning.md)).** The report no longer has an emergency-days section, because triage results are no longer stored.

- Status: accepted (2026-11-28)

## Context

Phase 9 adds two features:

- scanning medical reports with on-device OCR, using ML Kit on Android and Vision on iOS, under the `isLegible` contract;
- a PDF report for the gynecologist, covering cycles, pain trends, red days and adherence.

A medical report is the most sensitive data the app could hold. It carries the person's name, ID numbers, diagnoses and values. PRIV-1 keeps clinical data on the device. PRIV-2 limits the edge to a minimum, de-identified payload, and a scanned report cannot be reliably de-identified.

The app is not a medical device. Reading a value and calling it "high" or "normal" would interpret clinical data. An OCR misread then becomes a wrong statement about the person's health.

CardioNutri's `labScan` schema had an `isLegible` flag, so a model would not invent values from an unreadable photo. Its defaults (`isLegible: true`, `status: 'normal'`) let a failed parse look like a good one.

## Decision

**Scan**

- Text recognition runs only on the device:
  - Android: ML Kit text recognition, with the bundled Latin model, so it works offline and with no Play Services download.
  - iOS: Vision `VNRecognizeTextRequest` at the accurate level, with Spanish as the language.
- No image and no recognized text is ever sent to the edge or an LLM. `mcp-ocr-medical` (bootstrap spec) is not built.
- Legibility is one shared deterministic rule (`ScanRules`, shared commonMain, golden vectors `scan_legibility.json`). A scan is legible when both hold:
  - it has at least 40 letters and digits;
  - the recognizer confidence, averaged and weighted by each line's letters and digits, is at least 0.6.
- An illegible result carries no text and no date. The app stores nothing and asks for a clearer photo. Nothing defaults to legible.
- The app extracts no value and judges none. It may suggest the first valid, non-future date found in the text, and the user confirms it.
- The photo is not kept. The table `medical_report` (id, title, report date, recognized text, created at) is added by an additive migration in the encrypted database:
  - Android: Room version 3;
  - iOS: `user_version` 3.
- Erasing all data clears that table.

**Report**

- The summary is one shared deterministic rule (`ReportRules`, golden vectors `report_summary.json`). For the chosen period (the last 90 days by default), it covers:
  - period starts, found with the cycle engine's rules, and complete cycle lengths;
  - mean and maximum VAS per 7-day week;
  - the red, yellow and green day counts;
  - adherence, as check-in days over days in the period;
  - the days triage redirected to emergency.
- Each app draws the PDF on the device: Android `PdfDocument`, iOS `UIGraphicsPDFRenderer`.
- The PDF also lists the saved report titles and dates, never their text. It states that it is a self-tracking summary and not a diagnosis.
- The PDF is written to a temporary cache file, shared with the system share sheet only when the user asks, and deleted after sharing. Nothing is uploaded.

## Consequences

- Scans and the PDF work offline.
- No health document crosses the network, which keeps the GDPR art. 9 surface on the device.
- Lab values are not structured. A future value-tracking feature would need its own ADR, with user confirmation of every value and a clinical review.
- The legibility thresholds are a heuristic. They are pinned by vectors, so a change to them is visible and versioned (`ScanRules.RULES_VERSION`).
- ML Kit's bundled model adds about 4 MB per ABI to the Android app.
- ML Kit is documented to send API usage and performance metrics to Google. These are not images or text, but they still need a decision in the Phase 10 privacy review (DPIA): accept them and disclose them, or find an opt-out.
- The PDF file is deleted when the share flow returns. A target app that reads the file lazily may find it gone, which needs a check on a real device in Phase 10. A leftover file is cleared on the next export, when the screen closes, and on erase.
