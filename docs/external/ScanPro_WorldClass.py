#!/usr/bin/env python3
"""ScanPro Ultimate V2: A-D implementation and world-class quality candidate bundle. Python 3.9+, standard library only.

Run with no arguments to see help. `emit --out DIR` extracts review candidates.
`inventory` runs an actual Gradle release-resolution task, with no repository edits.
`catalog` builds offline notices from independently verified evidence.
`selftest` tests the Python tooling. Android candidates require local integration.
No automatic git commits, pushes, checkouts or writes into the repository.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

BRANCH = 'claude/awesome-clarke-ussjo3'
SOURCES = {}

SOURCES['READ_FIRST.md'] = r'''# ScanPro Ultimate: A-D implementation pack

Prepared 5 December 2026. This is real candidate source and audit tooling, not a patch
against the current tip. Git DNS failed in the authoring environment. No Android build,
repository edit, reservation, push, or Android test has been performed. All generated
files are for review outside your checkout. Reconcile with the actual tip before copying.

## Coordination: mandatory, before repository edits

* Use only `claude/awesome-clarke-ussjo3`. Read AGENTS.md, CLAUDE.md,
  AGENT_HANDOFF.md (relevant current entries), and the Rules and relevant task rows of
  AGENT_COORDINATION.md. Do not read entire large files. One task per session; use
  separate approved sessions for A, B, C and D. Confirm that the release freeze permits it.
* Claim the exact files/areas and Gradle slot. Reserve the next F row in AUDIT_FINDINGS.md
  and push that reservation first as required. Do not auto-select an F from a stale snapshot.
  This reservation push is separate from the one finished-task push. Do not create branches/PRs.
* Never edit scanner/DocumentEdgeDetector.kt, OpenCvScanProcessor.kt,
  scripts/scan-bench/**, data/PageEditor.kt, data/DocumentStore.kt or imaging/PdfExporter.kt
  while another agent owns them. C is an exception only AFTER R185/R186 are Fixed and
  explicit ownership is obtained. Verify R184 too: no stale positioned or free text.
  No polling. Stop if blocked. D already has CurvedPage, CurveDetector and a renderer;
  do not duplicate them. T78/F380 records existing work. T89 already made a store kit.
* Commit explicit owned pathspecs only. Never stash, reset, checkout ., add -A or force-push.
  Do not commit keys, local.properties, private scans or local evidence paths. British English.
  No new network permissions, analytics, accounts or cloud recognition.
* Run targeted tests while developing. For each code task, claim Gradle and run
  `./gradlew :app:testDebugUnitTest :app:lintDebug -Dorg.gradle.jvmargs=-Xmx3g -Pscanpro.testHeap=3g --max-workers=2`
  with the documented JDK. Never run connectedDebugAndroidTest (shared device rule).
  Follow CLAUDE.md's screen layout checks for UI changes. Report actual counts, failures
  and skips. Update AUDIT_FINDINGS.md, BUILD_AND_TEST.md, AGENT_HANDOFF.md, and
  ARCHITECTURE.md for structural/dependency changes; run `python3 -I scripts/remaining-work.py`.
  Commit B documentation separately with [skip ci]; final code commit must not be [skip ci].
  Push once per completed task after reservation. Mark review and report to coordinator.

## How to use the pack

`python3 ScanPro_All_In_One.py emit --out /tmp/scanpro-candidates`

`python3 ScanPro_All_In_One.py inventory --repo /path/to/ScanProUltimate --out /tmp/scanpro-audit --artifact /path/to/release.aab --confirm-coordination`

`python3 ScanPro_All_In_One.py catalog --inventory /tmp/scanpro-audit/inventory.json --evidence /path/to/reviewed-evidence.json --out /tmp/scanpro-licences`

Inventory resolves the Play release classpaths across participating modules. It is a
conservative candidate inventory: build tools/BOMs and R8-removed modules must be
classified with evidence, and all actually shipped assets/native code must be reconciled.
Supply every split or the actual AAB; repeat --artifact for more files. Inspect merged
manifest separately with apkanalyzer or bundletool. The audit output stays outside Git.
The script does not fetch licences from arbitrary URLs or pretend unknown terms are approved.

## A: complete offline licence compliance

1. Run inventory with -Pscanpro.allFilesAccess=false and a real release AAB. Resolve
   transitive dependencies for the base and on-demand modules, and inspect local AAR/JAR,
   native .so, fonts, model weights, dictionaries, assets, and vendor data/terms. Match
   actual versions and hash assets. Inspect original upstream LICENSE/NOTICE at pinned
   versions. No guessed versions; no using a licence name as its full text.
2. Create reviewed evidence JSON using the included schema example. Each resolved module
   and each packaged asset/native/font/model candidate needs an explicit disposition:
   shipped, not_shipped or first_party (with evidence). For shipped entries, supply exact
   version, SPDX identifier or vendor terms, full licence and notice texts, provenance,
   commercial status and obligations status. Include extra embedded dependencies not visible
   to Gradle. Group asset paths only when each path is explicitly covered. Do not mark an
   unresolved LGPL/GPL/vendor/model issue as cleared. The tool refuses unresolved rows.
3. Review R92 (jaudiotagger LGPL relinking/source obligations), ML Kit and Play SDK vendor
   terms, OpenCV native notices, Bouncy Castle, PDFBox, Manrope OFL, LiteRT and all model
   licences independently. Commercial use of LGPL is not automatically prohibited.
   CC-BY-NC and research-only terms are blockers absent separate valid permission.
   DocQuadNet is not approved for shipping per the current board. Do not package it.
4. Run catalog. Merge generated THIRD_PARTY_NOTICES.md with current project-specific
   notices; place generated licence_catalog.json in app/src/main/assets/third_party/.
   Keep all upstream required notices, copyright statements and source offers. The JSON
   includes full local texts, not links. Do not ship the example evidence as real data.
5. Search existing Settings > About licence UI. If present, reuse its navigation and theme
   and replace its data source; otherwise wire the supplied LicenceScreen composable into
   About, using existing navigation/back conventions. Move the XML strings into current
   resources; add translations according to CLAUDE.md. Adapt the candidate Robolectric
   Compose test to exercise the actual About route and generated asset; do not settle for
   testing a fixture alone. Add tests for missing/corrupt asset and long scrollable notices.
6. Verify full catalogue accessibility offline in an installed release build. Verify
   required source availability and attribution outside the app where licences require it.

## B: Play submission, docs only

Merge the included en-GB listing, screenshot shot list and declaration review into the
existing docs/playstore-release/ and docs/release/PLAY_STORE_CHECKLIST.md; preserve newer T89 materials.
Recheck exact current SDK disclosures and actual merged release permissions. Do not modify
application code for B. The health form is not a blanket No if drink-water reminders qualify
as a health feature under current Play rules; obtain a policy decision or correct the form.
Confirm the dataSync declaration with a real user-initiated export and notification; no
recording has been made. All-files flag must be false. No actual Play form was submitted.

## C: true invisible positioned PDF text (blocked until coordination clears)

Candidate code: PdfTextGeometry.kt and InvisiblePdfTextLayer.kt. It adds an original
small, empty-glyph embedded TrueType Type0/CID font, explicit ToUnicode mappings (one
CID per Unicode scalar, including non-BMP) and render mode 3. There is no dependency on
MakeACopy source and no need to bundle its font. The original glyphless design is also
used upstream; compare with pinned MakeACopy GlyphlessFont.java and PdfWriter.java if useful.

After R185/R186 and ownership clear, inspect the latest PdfExporter.kt and existing
OcrWord/ScanPage models. This helper intentionally takes a revision contract independent
of the evolving schema. Do not manufacture revision IDs just to satisfy it. Obtain the
real current rendered-image identity and OCR provenance from the fixed code. Build tokens
in stored reading order, using the corrected word text and the real normalised boxes;
include unpositioned corrections exactly once. Do not reconstruct words from stale OCR.
For redact/crop, use the final flattened image and verified OCR only. Convert redaction
geometry into that final image space. If it cannot be mapped, fail closed. Exclude
intersecting words; on redacted pages reject unpositioned text rather than risk leakage.

Remove the OLD Canvas OCR text path in PdfExporter.write (both the JPEG and lossless
branches). Do not add a second layer over old text. Record each page image placement
including margins even in the lossless branch. Keep current JPEG optimisation and lossless
image fallback, then append the new layer exactly once to the final image-only PDF using
PDDocument.load(..., MemoryUsageSetting.setupTempFileOnly()). The helper supports upright
raster pages: the renderer has already applied crop/rotation. Page /Rotate must be 0;
normalise page rotation first or explicitly implement and test the additional transform.
Use the actual image rect, NOT the whole media box. Write to an isolated temp output and
atomically publish only after successful save. Preserve prior valid files on errors,
except stale/redacted files must never be shared. No lossy text fallback on errors.

Integration outline (adapt to the latest actual types, not a drop-in patch):

```
val placement = PdfImagePlacement(left, top, drawWidth, drawHeight, pageHeight.toFloat())
InvisiblePdfTextLayer.append(doc, doc.getPage(index), placement,
    VerifiedPdfOcr(renderedRevision, recognisedRevision, tokens, redactionBoxes, hasRedactions))
```

The candidate font uses equal character advances, scaled to each whole word width;
selection inside complex-script words may be approximate. Test Latin/Devanagari/CJK,
combining marks, bidi and non-BMP in PDFBox AND independent readers; do not claim complete
PDF/A or perfect Unicode ordering. Current tests check basic extraction, order, positions,
redaction and revision rejection; add end-to-end PdfExporter tests, image-only mode,
manual correction cases, rotated source, multi-page, margins, compression, merge/split,
encryption and full redaction (including embedded images and all text layers). A helper
unit test is not proof that the entire export pipeline is secure. Unknown-geometry words
are flowed in a bounded invisible fallback layout, not claimed as actual image locations;
export must fail explicitly if the text will not fit. No silent truncation.

## D: existing curved-page implementation — finish, do not fork

The current branch contains CurvedPage.kt (quadratic curves, Coons patch, length sampling)
and ImageProcessor/CurveDetector. Inspect CropQuad's existing mid-edge fields, crop/edit
UI, persistence, rotation handling, preview and final renderer. Reuse existing schema;
only migrate Room if an actual missing persistent field is identified. Do not edit the
reserved PageEditor or DocumentStore. Request ownership if changes there are unavoidable.

Use included CurveAcceptanceTest as an independent synthetic ground-truth test of
CurvedPage.fillRows. It creates bowed horizontal text baselines analytically, samples the
production inverse mesh, then measures peak-to-peak output row spread (<1% height).
The geometry test alone is not the complete OpenCV/render pipeline. CurveRenderAcceptanceTest
adds a synthetic bitmap through the actual renderPreview/renderPage paths, detects dark
line centres and checks the same tolerance and original source hash. It requires actual
OpenCV host loading, and has not been run here. Add asymmetric bow, identity, bounds, rotated
source, cancellation, extreme fold, source hash unchanged and edit persistence tests.

The included CurveMidpointControls is a small optional Compose overlay for the two
midpoint handles, if the existing crop screen lacks appropriate controls. It uses a
normalised image rectangle supplied by the existing preview layout; integrate with
existing crop geometry and callbacks, preserve accessibility and corner handles.
Convert absolute normalised handle locations into CropQuad.topBow/bottomBow offsets
by subtracting the midpoint of the corresponding two corners (these fields are offsets,
not absolute coordinates). CropQuad.straightened() clears the existing bow fields.
Use the existing preview renderer for a Before/After toggle, reset only curve points
unless the user explicitly resets the entire edit; final commit uses the full-size render
path, not a preview screenshot. Verify non-destructive persistence/undo/redo and existing
memory/HD policies. Do not ship a second renderer or make unsupported edits just because
this pack includes candidate code.

## Evidence and decisions

- Original project: https://github.com/sharkshinny-star/ScanProUltimate (specified branch).
- Upstream reference: https://github.com/egdels/makeacopy (pin before borrowing).
- No direct upstream files copied. The blank TTF in the PDF candidate was generated
  for this pack with FontTools, with two empty glyphs; FontTools is not an app dependency.
- No commercial permission asserted. The inventory requires evidence, not legal advice.
- The included Kotlin and Android tests have NOT been built against the repository.
  Use the real Gradle gate; never claim tests passed from merely generating them.
'''

SOURCES['tools/release-inventory.init.gradle'] = r'''import groovy.json.JsonOutput
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier

gradle.projectsEvaluated {
    def root = gradle.rootProject
    root.tasks.register('scanproAuditReleaseInventory') {
        doLast {
            def rows = []
            root.allprojects.each { p ->
                def c = p.configurations.findByName('releaseRuntimeClasspath')
                if (c != null && c.canBeResolved) {
                    c.incoming.resolutionResult.allComponents.each { component ->
                        def id = component.id
                        if (id instanceof ModuleComponentIdentifier) {
                            rows << [kind:'module', id:"${id.group}:${id.module}:${id.version}".toString(),
                                project:p.path, name:id.module, version:id.version]
                        }
                    }
                    // Resolve actual artifacts, including local file dependencies. Fail on unresolved artifacts.
                    c.incoming.artifacts.artifacts.each { a ->
                        def cid = a.id.componentIdentifier
                        rows << [kind:'artifact', project:p.path, component:cid.displayName,
                            external:cid instanceof ModuleComponentIdentifier,
                            projectComponent:cid instanceof ProjectComponentIdentifier,
                            path:a.file.absolutePath, filename:a.file.name]
                    }
                    c.incoming.resolutionResult.allDependencies.each { dep ->
                        if (dep instanceof org.gradle.api.artifacts.result.UnresolvedDependencyResult) {
                            throw new GradleException("Unresolved release dependency: ${dep.attempted}")
                        }
                    }
                }
            }
            if (!rows.any { it.kind == 'module' && it.project == ':app' }) {
                throw new GradleException('No :app releaseRuntimeClasspath resolved; inspect actual variant names.')
            }
            def out = root.findProperty('scanpro.auditOutput')
            if (!out) throw new GradleException('Supply -Pscanpro.auditOutput=...')
            new File(out.toString()).text = JsonOutput.prettyPrint(JsonOutput.toJson(rows))
        }
    }
}
'''

SOURCES['app/src/main/java/com/example/scanpro/licences/LicenceScreen.kt'] = r'''package com.example.scanpro.licences

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class LicenceEntry(val id: String, val name: String, val version: String,
    val licence: String, val notice: String, val fullTexts: List<String>)

internal object LicenceCatalogue {
    fun load(context: Context): List<LicenceEntry> {
        val root = context.assets.open("third_party/licence_catalog.json").bufferedReader(Charsets.UTF_8)
            .use { JSONObject(it.readText()) }
        require(root.getInt("schema") == 1)
        val rows = root.getJSONArray("entries")
        val result = (0 until rows.length()).map { i ->
            val r = rows.getJSONObject(i)
            val texts = r.getJSONArray("fullTexts")
            LicenceEntry(r.getString("id"), r.getString("name"), r.getString("version"),
                r.getString("licence"), r.getString("notice"),
                (0 until texts.length()).map { texts.getString(it) })
        }
        require(result.isNotEmpty() && result.map { it.id }.distinct().size == result.size)
        require(result.all { it.fullTexts.isNotEmpty() && it.fullTexts.all(String::isNotBlank) })
        return result.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }
    }
}

@Composable
fun LicenceScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var attempt by rememberSaveable { mutableStateOf(0) }
    val result by produceState<Result<List<LicenceEntry>>?>(null, context, attempt) {
        value = null
        value = try { Result.success(withContext(Dispatchers.IO) { LicenceCatalogue.load(context) }) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { Result.failure(failure) }
    }
    Column(modifier.fillMaxSize().padding(16.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.sp_licences_back)) }
        Text(stringResource(R.string.sp_licences_title), style = MaterialTheme.typography.headlineSmall)
        val loaded = result
        when {
            loaded == null -> Text(stringResource(R.string.sp_licences_loading))
            loaded.isFailure -> {
                Text(stringResource(R.string.sp_licences_error))
                Button(onClick = { attempt++ }) { Text(stringResource(R.string.sp_licences_retry)) }
            }
            else -> LicenceList(loaded.getOrThrow(), Modifier.weight(1f))
        }
    }
}

@Composable
internal fun LicenceList(entries: List<LicenceEntry>, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(modifier.fillMaxWidth().testTag("licence_list")) {
        items(entries, key = { it.id }) { entry ->
            val open = expanded == entry.id
            TextButton(onClick = { expanded = if (open) null else entry.id }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                    Text("${entry.version} · ${entry.licence}")
                    Text(stringResource(if (open) R.string.sp_licences_hide else R.string.sp_licences_show))
                }
            }
            if (open) SelectionContainer {
                Column(Modifier.padding(8.dp)) {
                    if (entry.notice.isNotBlank()) Text(entry.notice)
                    entry.fullTexts.forEach { body -> Text(body, Modifier.padding(vertical = 8.dp)) }
                }
            }
            HorizontalDivider()
        }
    }
}
'''

SOURCES['app/src/main/res/values/scanpro_licence_strings.xml'] = '''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="sp_licences_title">Open-source licences and third-party notices</string>
    <string name="sp_licences_back">Back</string>
    <string name="sp_licences_loading">Loading licences…</string>
    <string name="sp_licences_error">The offline licence catalogue could not be loaded.</string>
    <string name="sp_licences_retry">Try again</string>
    <string name="sp_licences_show">Read full licence</string>
    <string name="sp_licences_hide">Hide licence</string>
    <string name="sp_curve_top">Top curve control</string>
    <string name="sp_curve_bottom">Bottom curve control</string>
    <string name="sp_curve_up">Move up</string>
    <string name="sp_curve_down">Move down</string>
    <string name="sp_curve_left">Move left</string>
    <string name="sp_curve_right">Move right</string>
</resources>
'''

SOURCES['app/src/test/java/com/example/scanpro/licences/LicenceScreenTest.kt'] = r'''package com.example.scanpro.licences

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LicenceScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun offlineScreenDisplaysKnownLibrary() {
        // Requires the real generated catalogue in app/src/main/assets/third_party/.
        compose.setContent { MaterialTheme { LicenceScreen(onBack = {}) } }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onNodeWithTag("licence_list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("licence_list").performScrollToNode(hasText("PDFBox", substring = true))
        compose.onNodeWithText("PDFBox", substring = true).assertIsDisplayed().performClick()
        // Real Apache text, not a fake fixture. Adapt semantics to the existing About route.
        compose.onNodeWithText("Apache License", substring = true).assertExists()
    }
}
'''

SOURCES['app/src/main/java/com/example/scanpro/imaging/PdfTextGeometry.kt'] = r'''package com.example.scanpro.imaging

/** Normalised coordinates refer only to the final, upright, securely flattened raster. */
internal data class PdfOcrBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() && it in 0f..1f })
        require(right > left && bottom > top)
    }
    fun intersects(other: PdfOcrBox): Boolean = left < other.right && right > other.left &&
        top < other.bottom && bottom > other.top
}
internal data class PdfOcrToken(val text: String, val box: PdfOcrBox?)
internal data class VerifiedPdfOcr(val renderedRevision: String, val recognisedRevision: String,
    val tokens: List<PdfOcrToken>, val redactions: List<PdfOcrBox> = emptyList(),
    val hasRedactions: Boolean = false) {
    fun safeTokens(): List<PdfOcrToken> {
        require(renderedRevision.isNotBlank() && renderedRevision == recognisedRevision) { "Stale OCR revision" }
        require(!hasRedactions || redactions.isNotEmpty()) { "Missing redaction geometry" }
        val hasMasks = hasRedactions || redactions.isNotEmpty()
        require(!hasMasks || tokens.none { it.box == null && it.text.isNotBlank() }) {
            "Unpositioned text cannot be verified on a redacted page"
        }
        return tokens.filter { token -> token.text.isNotBlank() &&
            (token.box == null || redactions.none { it.intersects(token.box) }) }
    }
}
internal data class PdfWordPlacement(val x: Float, val y: Float, val width: Float, val height: Float)
internal data class PdfImagePlacement(val left: Float, val top: Float, val width: Float,
    val height: Float, val pageHeight: Float) {
    init {
        require(listOf(left, top, width, height, pageHeight).all(Float::isFinite))
        require(left >= 0 && top >= 0 && width > 0 && height > 0 && top + height <= pageHeight + 0.01f)
    }
    fun map(box: PdfOcrBox) = PdfWordPlacement(left + box.left * width,
        pageHeight - top - box.bottom * height, (box.right - box.left) * width,
        (box.bottom - box.top) * height)
}

/** One CID per Unicode scalar, not per UTF-16 code unit. Reject malformed surrogate data. */
internal class OcrCidBook {
    private val codes = linkedMapOf<Int, Int>()
    val entries: Map<Int, Int> get() = codes.toMap()
    fun scalars(text: String): List<Int> {
        val out = ArrayList<Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            require(cp !in 0xD800..0xDFFF) { "Malformed Unicode" }
            out += cp
            i += Character.charCount(cp)
        }
        return out
    }
    fun register(text: String) {
        for (cp in scalars(text)) if (cp !in codes) {
            require(codes.size < 65535) { "Too many distinct Unicode scalars in one page" }
            codes[cp] = codes.size + 1
        }
    }
    fun encode(text: String): String = scalars(text).joinToString("") { hex4(codes.getValue(it)) }
    fun toUnicode(): String = buildString {
        append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
        append("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
        append("/CMapName /ScanProOcrUCS def\n/CMapType 2 def\n")
        append("1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
        for (batch in codes.entries.chunked(100)) {
            append("${batch.size} beginbfchar\n")
            for ((cp, cid) in batch) {
                append("<${hex4(cid)}> <")
                Character.toChars(cp).forEach { append(hex4(it.code)) }
                append(">\n")
            }
            append("endbfchar\n")
        }
        append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
    }
    private fun hex4(value: Int) = value.toString(16).uppercase(java.util.Locale.ROOT).padStart(4, '0')
}
'''

SOURCES['app/src/main/java/com/example/scanpro/imaging/InvisiblePdfTextLayer.kt'] = r'''package com.example.scanpro.imaging

import android.util.Base64
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import java.io.ByteArrayInputStream
import java.math.BigDecimal

/** Append once to an image-only page. Never append over existing/stale OCR. */
internal object InvisiblePdfTextLayer {
    // Original minimal TrueType generated for this implementation; two blank glyphs, 1000 UPM.
    private const val FONT = "AAEAAAAKAIAAAwAgT1MvMkjnSSgAAAEoAAAAYGNtYXAADABzAAABkAAAADRnbHlmAAAAAAAAAcwAAAABaGVhZCGysuAAAACsAAAANmhoZWED6QPqAAAA5AAAACRobXR4A+gAAAAAAYgAAAAGbG9jYQAAAAAAAAHEAAAABm1heHAAAwACAAABCAAAACBuYW1lbGPZVAAAAdAAAAEmcG9zdG1nc80AAAL4AAAALAABAAAAAQAADQ4Afl8PPPUAAwPoAAAAAOFOOQAAAAAA4U45AAAAAAAAAAAAAAAAAwACAAAAAAAAAAEAAAPoAAAAAAPoAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAEAAAACAAAAAAAAAAAAAgAAAAAAAAAAAAAAAAAAAAAAAwPoAZAABQAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAPz8/PwAAACAAIAPoAAAAAAPoAAAAAAAAAAAAAAH0A+gAAAAgAAAD6AAAAAAAAAAAAAIAAAADAAAAFAADAAEAAAAUAAQAIAAAAAQABAABAAAAIP//AAAAIP///+EAAQAAAAAAAAAAAAAAAAAAAAAAAAAKAH4AAQAAAAAAAQARAAAAAQAAAAAAAgAHABEAAQAAAAAAAwARABgAAQAAAAAABAARAAAAAQAAAAAABgAPACkAAwABBAkAAQAiADgAAwABBAkAAgAOAFoAAwABBAkAAwAiAGgAAwABBAkABAAiADgAAwABBAkABgAeAIpTY2FuUHJvIE9DUiBCbGFua1JlZ3VsYXJTY2FuUHJvT0NSQmxhbmstMVNjYW5Qcm9PQ1JCbGFuawBTAGMAYQBuAFAAcgBvACAATwBDAFIAIABCAGwAYQBuAGsAUgBlAGcAdQBsAGEAcgBTAGMAYQBuAFAAcgBvAE8AQwBSAEIAbABhAG4AawAtADEAUwBjAGEAbgBQAHIAbwBPAEMAUgBCAGwAYQBuAGsAAAACAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAIAAAECBWJsYW5r"
    private fun name(s: String) = COSName.getPDFName(s)
    private fun arr(vararg ints: Int) = COSArray().apply { ints.forEach { add(COSInteger.get(it.toLong())) } }
    private fun stream(doc: PDDocument, bytes: ByteArray) =
        PDStream(doc, ByteArrayInputStream(bytes), COSName.FLATE_DECODE).cosObject
    private fun num(value: Float): String {
        require(value.isFinite())
        return BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }

    private fun installFont(doc: PDDocument, page: PDPage, book: OcrCidBook): String {
        val base = "ScanProOCRBlank"
        val fontBytes = Base64.decode(FONT, Base64.DEFAULT)
        val fontFile = stream(doc, fontBytes).apply { setInt(name("Length1"), fontBytes.size) }
        val descriptor = COSDictionary().apply {
            setName(COSName.TYPE, "FontDescriptor")
            setName(name("FontName"), base)
            setInt(name("Flags"), 4) // Symbolic; encoding is the explicit CID map.
            setItem(name("FontBBox"), arr(0, 0, 1000, 1000))
            setInt(name("Ascent"), 1000); setInt(name("Descent"), 0)
            setInt(name("CapHeight"), 1000); setInt(name("ItalicAngle"), 0)
            setInt(name("StemV"), 80); setItem(name("FontFile2"), fontFile)
        }
        val system = COSDictionary().apply {
            setString(name("Registry"), "Adobe"); setString(name("Ordering"), "Identity")
            setInt(name("Supplement"), 0)
        }
        val glyphMap = ByteArray((book.entries.size + 1) * 2)
        for (cid in 1..book.entries.size) glyphMap[cid * 2 + 1] = 1 // GID 1 for every nonzero CID
        val descendant = COSDictionary().apply {
            setName(COSName.TYPE, "Font"); setName(COSName.SUBTYPE, "CIDFontType2")
            setName(name("BaseFont"), base); setItem(name("CIDSystemInfo"), system)
            setItem(name("FontDescriptor"), descriptor); setInt(name("DW"), 1000)
            setItem(name("CIDToGIDMap"), stream(doc, glyphMap))
        }
        val type0 = COSDictionary().apply {
            setName(COSName.TYPE, "Font"); setName(COSName.SUBTYPE, "Type0")
            setName(name("BaseFont"), base); setName(name("Encoding"), "Identity-H")
            setItem(name("DescendantFonts"), COSArray().apply { add(descendant) })
            setItem(name("ToUnicode"), stream(doc, book.toUnicode().toByteArray(Charsets.US_ASCII)))
        }
        val resources = page.resources ?: PDResources().also { page.resources = it }
        val dictionary = resources.cosObject
        val fonts = dictionary.getDictionaryObject(COSName.FONT) as? COSDictionary
            ?: COSDictionary().also { dictionary.setItem(COSName.FONT, it) }
        var index = 0
        while (fonts.containsKey(name("SPocr$index"))) index++
        val key = "SPocr$index"
        fonts.setItem(name(key), type0)
        return key
    }

    /** Flow unknown-geometry tokens across a separate hidden text layout, not one pile.
     * Its positions are not evidence of actual locations. No fallback on redacted pages. */
    private fun placements(tokens: List<PdfOcrToken>, image: PdfImagePlacement): List<Pair<String, PdfWordPlacement>> {
        val result = ArrayList<Pair<String, PdfWordPlacement>>()
        val pitch = 4f
        var x = image.left
        var y = image.pageHeight - image.top - pitch
        for (token in tokens) {
            val box = token.box
            if (box != null) { result += token.text to image.map(box); continue }
            // Split legacy/free text into flowing words. Preserve whitespace as extraction separators.
            for (word in token.text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                val desired = (word.codePointCount(0, word.length) * 2f).coerceAtLeast(2f)
                val width = desired.coerceAtMost(image.width)
                if (x + width > image.left + image.width) { x = image.left; y -= pitch }
                require(y >= image.pageHeight - image.top - image.height) { "Unpositioned OCR exceeds page layout" }
                result += word to PdfWordPlacement(x, y, width, pitch)
                x += width + 2f
            }
        }
        return result
    }

    @Suppress("DEPRECATION") // Raw hex CID codes: showText would re-encode them through the font.
    fun append(doc: PDDocument, page: PDPage, image: PdfImagePlacement, ocr: VerifiedPdfOcr) {
        require(page.rotation % 360 == 0) { "Normalise PDF page rotation first" }
        val media = page.mediaBox
        require(kotlin.math.abs(media.lowerLeftX) < 0.01f && kotlin.math.abs(media.lowerLeftY) < 0.01f)
        require(kotlin.math.abs(media.height - image.pageHeight) < 0.01f && image.left + image.width <= media.width + 0.01f)
        val placed = placements(ocr.safeTokens(), image)
        if (placed.isEmpty()) return
        val book = OcrCidBook()
        placed.forEach { (text, _) -> book.register(text) }
        val font = installFont(doc, page, book)
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
            out.appendRawCommands("q\nBT\n3 Tr\n0 Tc\n0 Tw\n0 Ts\n")
            for ((text, p) in placed) {
                val count = text.codePointCount(0, text.length)
                val horizontal = 100f * (p.width / count) / p.height
                // Constant glyph advance is 1 em; horizontal scaling fits the complete word box.
                out.appendRawCommands("/$font ${num(p.height)} Tf\n${num(horizontal)} Tz\n" +
                    "1 0 0 1 ${num(p.x)} ${num(p.y)} Tm\n<${book.encode(text)}> Tj\n")
            }
            out.appendRawCommands("ET\nQ\n")
        }
    }
}
'''

SOURCES['app/src/test/java/com/example/scanpro/imaging/InvisiblePdfTextLayerTest.kt'] = r'''package com.example.scanpro.imaging

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InvisiblePdfTextLayerTest {
    @Before fun init() { PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Context>()) }
    private val image = PdfImagePlacement(20f, 40f, 500f, 700f, 842f)
    private val first = PdfOcrBox(.1f, .1f, .3f, .13f)
    private val second = PdfOcrBox(.4f, .1f, .65f, .13f)
    private val third = PdfOcrBox(.1f, .2f, .3f, .23f)
    private fun write(ocr: VerifiedPdfOcr): ByteArray = PDDocument().use { doc ->
        val page = PDPage(PDRectangle(595f, 842f)); doc.addPage(page)
        InvisiblePdfTextLayer.append(doc, page, image, ocr)
        ByteArrayOutputStream().use { bytes -> doc.save(bytes); bytes.toByteArray() }
    }
    @Test fun unicodeReadingOrderAndPositions() {
        val words = listOf(PdfOcrToken("Invoice", first), PdfOcrToken("भारत", second), PdfOcrToken("中文", third))
        PDDocument.load(write(VerifiedPdfOcr("v1", "v1", words))).use { doc ->
            val positions = mutableListOf<TextPosition>()
            val stripper = object : PDFTextStripper() {
                override fun processTextPosition(text: TextPosition) {
                    positions += text; super.processTextPosition(text)
                }
            }
            stripper.sortByPosition = false
            val text = stripper.getText(doc)
            assertTrue(text, text.contains("Invoice")); assertTrue(text, text.contains("भारत")); assertTrue(text, text.contains("中文"))
            assertTrue(text.indexOf("Invoice") < text.indexOf("भारत")); assertTrue(text.indexOf("भारत") < text.indexOf("中文"))
            val start = positions.first { it.unicode == "I" }
            assertEquals(image.map(first).x, start.xDirAdj, 1f)
            assertEquals(image.pageHeight - image.map(first).y, start.yDirAdj, 1f)
            assertEquals(image.map(first).width / "Invoice".length, start.widthDirAdj, 1f)
            val operators = doc.getPage(0).contents.bufferedReader(Charsets.US_ASCII).use { it.readText() }
            assertTrue(operators.contains("3 Tr"))
        }
    }
    @Test fun redactedWordIsAbsent() {
        val ocr = VerifiedPdfOcr("v2", "v2", listOf(PdfOcrToken("PUBLIC", first), PdfOcrToken("SECRET", second)),
            redactions = listOf(second), hasRedactions = true)
        PDDocument.load(write(ocr)).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("PUBLIC")); assertFalse(text.contains("SECRET"))
        }
    }
    @Test fun staleRevisionFailsClosed() {
        assertThrows(IllegalArgumentException::class.java) {
            write(VerifiedPdfOcr("new", "old", listOf(PdfOcrToken("OLD", first))))
        }
    }
    @Test fun unpositionedRedactionFailsClosed() {
        assertThrows(IllegalArgumentException::class.java) {
            write(VerifiedPdfOcr("new", "new", listOf(PdfOcrToken("UNKNOWN", null)), listOf(second), true))
        }
    }
    @Test fun unpositionedTextExtractsWithoutTruncation() {
        PDDocument.load(write(VerifiedPdfOcr("v1", "v1", listOf(PdfOcrToken("legacy one two", null))))).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("legacy")); assertTrue(text.contains("one")); assertTrue(text.contains("two"))
        }
    }
    @Test fun nonBmpCidUsesWholeScalar() {
        val book = OcrCidBook(); book.register("A\uD840\uDC00")
        assertEquals("00010002", book.encode("A\uD840\uDC00"))
        assertTrue(book.toUnicode().contains("<0002> <D840DC00>"))
    }
}
'''

SOURCES['app/src/test/java/com/example/scanpro/imaging/CurveAcceptanceTest.kt'] = r'''package com.example.scanpro.imaging

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/** Independent synthetic ground truth for the existing CurvedPage inverse mesh.
 * Source bands follow a known analytic bow, not the production coons() implementation. */
class CurveAcceptanceTest {
    @Test fun curvedTextLinesBecomeStraightWithinOnePercent() {
        val width = 401; val height = 301
        val leftX = 20f; val rightX = 380f
        val topY = 30f; val bottomY = 270f
        val topBow = 24f; val bottomBow = 12f
        val tl = CurvedPage.Pt(leftX, topY); val tr = CurvedPage.Pt(rightX, topY)
        val bl = CurvedPage.Pt(leftX, bottomY); val br = CurvedPage.Pt(rightX, bottomY)
        fun lerp(a: CurvedPage.Pt, b: CurvedPage.Pt, t: Float) = a * (1f-t) + b*t
        val top = CurvedPage.evenlySpaced(tl, CurvedPage.control(tl, CurvedPage.Pt(200f, topY+topBow), tr), tr, width)
        val bottom = CurvedPage.evenlySpaced(bl, CurvedPage.control(bl, CurvedPage.Pt(200f, bottomY+bottomBow), br), br, width)
        val left = Array(height) { lerp(tl, bl, it/(height-1f)) }
        val right = Array(height) { lerp(tr, br, it/(height-1f)) }
        val x = FloatArray(width*height); val y = FloatArray(width*height)
        CurvedPage.fillRows(top, bottom, left, right, 0, height, x, y)
        fun sourceLine(sx: Float, v: Float): Float {
            val u = (sx-leftX)/(rightX-leftX)
            val bow = 4*u*(1-u)
            return topY + topBow*bow + v*((bottomY-topY)+(bottomBow-topBow)*bow)
        }
        // Equal arc-length sampling on differently bowed boundaries is not exactly the same
        // as equal x; tolerance measures the resulting residual, rather than assuming zero.
        for (v in listOf(.2f, .4f, .6f, .8f)) {
            val rows = (5 until width-5).map { col ->
                (0 until height).minBy { row ->
                    val i = row*width+col
                    abs(y[i]-sourceLine(x[i], v))
                }
            }
            val spread = rows.maxOrNull()!! - rows.minOrNull()!!
            assertTrue("v=$v spread=$spread", spread < .01f*height)
            assertTrue(abs(rows.average() - (v*(height-1)).roundToInt()) < .01f*height)
        }
    }
}
'''

SOURCES['app/src/test/java/com/example/scanpro/imaging/CurveRenderAcceptanceTest.kt'] = r'''package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.scanpro.data.CropQuad
import com.example.scanpro.data.NormalizedPoint
import com.example.scanpro.data.PageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt

/** End-to-end candidate: actual ImageProcessor and OpenCV, not a simulated warp.
 * The local test environment must load the project's real host OpenCV runtime. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CurveRenderAcceptanceTest {
    @get:Rule val temporary = TemporaryFolder()
    @Test fun previewAndFinalRenderFlattenSyntheticPageWithoutEditingSource() {
        val w = 801; val h = 601
        val source = temporary.newFile("curved.png")
        val target = temporary.newFile("flat.jpg")
        val lines = listOf(.2f, .4f, .6f, .8f)
        val pixels = IntArray(w*h) { Color.WHITE }
        for (x in 40..760) {
            val u = (x-40)/720f
            val bend = 4*u*(1-u)
            for (v in lines) {
                val y = (60f+48f*bend+v*(480f-24f*bend)).roundToInt()
                for (dy in -3..3) pixels[(y+dy)*w+x] = Color.BLACK
            }
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).let { bmp ->
            try { source.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
            finally { bmp.recycle() }
        }
        fun digest() = MessageDigest.getInstance("SHA-256").digest(source.readBytes()).toList()
        val original = digest()
        fun p(x: Float, y: Float) = NormalizedPoint(x/w, y/h)
        val crop = CropQuad(topLeft = p(40f,60f), topRight = p(760f,60f),
            bottomRight = p(760f,540f), bottomLeft = p(40f,540f),
            topBow = p(0f,48f), bottomBow = p(0f,24f))
        fun checkLines(bitmap: Bitmap) {
            try {
                for (v in lines) {
                    val expected = v*(bitmap.height-1)
                    val radius = (.075f*bitmap.height).roundToInt()
                    val centres = (15 until bitmap.width-15 step 7).map { x ->
                        val range = ((expected.roundToInt()-radius).coerceAtLeast(0))..
                            ((expected.roundToInt()+radius).coerceAtMost(bitmap.height-1))
                        val dark = range.filter { y -> Color.red(bitmap.getPixel(x,y)) < 140 }
                        assertTrue("Missing line $v at column $x", dark.isNotEmpty())
                        dark.average()
                    }
                    assertTrue("Line $v varies by ${centres.maxOrNull()!!-centres.minOrNull()!!} px",
                        centres.maxOrNull()!!-centres.minOrNull()!! < .01*bitmap.height)
                    assertTrue(abs(centres.average()-expected) < .01*bitmap.height)
                }
            } finally { bitmap.recycle() }
        }
        checkLines(ImageProcessor.renderPreview(source, PageFilter.ORIGINAL, 0, crop, maxDimension = 500))
        ImageProcessor.renderPage(source, target, PageFilter.ORIGINAL, 0, crop)
        val full = requireNotNull(BitmapFactory.decodeFile(target.absolutePath))
        assertTrue("Final render must not be the 500 px preview", maxOf(full.width, full.height) > 500)
        checkLines(full)
        assertEquals(original, digest())
        assertTrue(!crop.straightened().isCurved)
    }
}
'''

SOURCES['app/src/main/java/com/example/scanpro/imaging/CurveMidpointControls.kt'] = r'''package com.example.scanpro.imaging

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import kotlin.math.roundToInt

/** Overlay only, if the existing crop UI needs handles. imageRect is in the parent Box's px space.
 * Midpoints are on the curve, not Bezier control points. Parent owns validation, preview and persistence. */
@Composable
internal fun BoxScope.CurveMidpointControls(imageRect: Rect, top: Offset, bottom: Offset,
    onTopChange: (Offset) -> Unit, onBottomChange: (Offset) -> Unit) {
    if (imageRect.width <= 0f || imageRect.height <= 0f) return
    CurveHandle(imageRect, top, stringResource(R.string.sp_curve_top), onTopChange)
    CurveHandle(imageRect, bottom, stringResource(R.string.sp_curve_bottom), onBottomChange)
}
@Composable
private fun BoxScope.CurveHandle(rect: Rect, normalised: Offset, description: String, onChange: (Offset) -> Unit) {
    val current by rememberUpdatedState(normalised)
    val change by rememberUpdatedState(onChange)
    val radius = with(LocalDensity.current) { 24.dp.toPx() }
    val up = stringResource(R.string.sp_curve_up); val down = stringResource(R.string.sp_curve_down)
    val left = stringResource(R.string.sp_curve_left); val right = stringResource(R.string.sp_curve_right)
    fun clamped(o: Offset) = Offset(o.x.coerceIn(0f, 1f), o.y.coerceIn(0f, 1f))
    Box(Modifier.offset {
        IntOffset((rect.left+normalised.x*rect.width-radius).roundToInt(),
            (rect.top+normalised.y*rect.height-radius).roundToInt())
    }.size(48.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .75f), CircleShape)
        .semantics {
            contentDescription = description
            customActions = listOf(
                CustomAccessibilityAction(up) { change(clamped(current+Offset(0f,-.01f))); true },
                CustomAccessibilityAction(down) { change(clamped(current+Offset(0f,.01f))); true },
                CustomAccessibilityAction(left) { change(clamped(current+Offset(-.01f,0f))); true },
                CustomAccessibilityAction(right) { change(clamped(current+Offset(.01f,0f))); true })
        }.pointerInput(rect) {
            var pending = current
            detectDragGestures(onDragStart = { pending = current }) { event, delta ->
                event.consume()
                pending = clamped(pending + Offset(delta.x/rect.width, delta.y/rect.height))
                change(pending)
            }
        })
}
'''

SOURCES['docs/playstore-release/DECLARATION_RECHECK_DRAFT.md'] = '# Play submission recheck — 5 December 2026\n\nStatus: source-level review only. Not an approved Play Console declaration. Git checkout, Gradle resolution, release packaging and on-device verification were unavailable. Merge these findings into the existing docs/release/PLAY_STORE_CHECKLIST.md and PLAYSTORE_DECLARATIONS.md after claiming the task on the coordination board. Do not replace newer entries wholesale.\n\n## Data safety and privacy\n\nCorrect the checklist\'s statement that INTERNET is only for translation downloads. The source manifest also describes OCR model and scanner-component downloads and ML Kit diagnostic information. Google documents on-device processing of ML Kit inputs and outputs, but its SDKs can transmit technical data. Do not claim zero data collection or that the app never uses the internet.\n\nProposed disclosure summary: ScanPro has no developer-operated account, analytics or document processing service. Document images and OCR text are processed locally. Optional model/component downloads and Google SDK diagnostics may require connectivity. ML Kit describes device/application metadata, identifiers, configuration, performance and error information; Language ID can report identified languages and Translate can report configured languages and use Firebase installations/remote configuration. Treat SDK collection as part of the app\'s disclosure. Verify the exact SDK versions in the release runtime graph, including dynamic features, against the applicable vendor disclosures.\n\n| Question | Proposed answer / action |\n|---|---|\n| Any collected data? | Yes; ML Kit SDK collection applies. |\n| Encrypted in transit? | Google\'s listed ML Kit collection uses HTTPS; confirm all other release SDK paths before answering Yes. |\n| Diagnostics / other app performance data | Declare applicable collected metrics; evaluate purposes including analytics and app functionality where the SDK uses data for delivery. |\n| Device or other IDs | Declare applicable ML Kit and Firebase identifiers. |\n| Photos, files and documents, OCR text | No automatic upload for recognition; verify all current network and sharing paths. User-directed export/share must be described according to the actual data-safety rules. |\n| Shared data | ML Kit says it does not transfer the listed data to third parties; evaluate Play\'s service-provider exception and other SDKs separately. |\n| Data deletion | No ScanPro account or developer-held document collection; verify applicable SDK deletion and support-request handling before answering. |\n| Feature Delivery | Review device metadata and app version used for module delivery. |\n| In-app Review | Google handles user-entered rating/review data; public reviews and closed-test feedback have distinct visibility. Verify the applicable Play disclosure treatment, rather than asserting no other SDK data. |\n| User-sent support emails | Review whether diagnostic data is collected by the developer via optional support email and disclose accordingly. No automatic crash upload is described in the project docs. |\n\nSources:\n- https://developers.google.com/ml-kit/android-data-disclosure\n- https://developers.google.com/ml-kit/terms\n- https://developer.android.com/guide/playcore/feature-delivery\n- https://developer.android.com/guide/playcore/in-app-review\n\nKeep the privacy policy and live Data safety answers consistent. The owner must confirm the final answers.\n\n## Foreground service (dataSync)\n\nUse cases: local processing — import/export and other user-initiated processing (only the use cases actually implemented).\n\nProposed declaration: When a user starts a long document operation, such as importing pages, recognising text, merging or compressing a PDF, or exporting a document, ScanPro carries out that operation on the device. A foreground notification indicates progress while the user switches apps. The operation can be cancelled through the available cancellation control. Interrupting the operation may require the user to repeat the work. Documents are not uploaded for these operations.\n\nVerify actual cancellation, notification and atomic-file behaviour. Do not claim partial files are lost if the implementation safely discards them. Supply the real video specified in SCREENSHOT_SHOT_LIST_DRAFT.md. Source: https://support.google.com/googleplay/android-developer/answer/13392821?hl=en-GB\n\n## Permissions\n\nSource evidence: the main manifest declares CAMERA, INTERNET, USE_BIOMETRIC, FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC, POST_NOTIFICATIONS, MANAGE_EXTERNAL_STORAGE and READ_EXTERNAL_STORAGE limited to API 29. The release build with `-Pscanpro.allFilesAccess=false` selects `app/src/noAllFilesAccess/AndroidManifest.xml`, whose removal directive removes MANAGE_EXTERNAL_STORAGE. The Gradle configuration contains a Play bundle check for that permission.\n\nThis is not the final merged permission inventory: transitive manifests may contribute additional permissions and services. Inspect the exact signed AAB and every dynamic feature manifest before upload, including checks for MANAGE_EXTERNAL_STORAGE and AD_ID. Do not submit an all-files-access declaration for the build that omits it. Confirm READ_EXTERNAL_STORAGE behaviour on applicable legacy Android releases. Use the system picker in listing screenshots.\n\nExample local evidence commands (not run here; use repo\'s documented JDK and build procedure):\n\n```sh\n./gradlew :app:dependencies --configuration releaseRuntimeClasspath -Pscanpro.allFilesAccess=false --max-workers=2\n./gradlew :app:tasks --all\n# Build the actual Play release once, with legitimate local signing settings.\n./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false -Dorg.gradle.jvmargs=-Xmx3g --max-workers=2\n# Inspect the produced bundle with the locally installed bundletool:\njava -jar "$BUNDLETOOL_JAR" dump manifest --bundle=app/build/outputs/bundle/release/app-release.aab --module=base\n```\n\n## App access\n\nProposed reviewer note: No ScanPro account or login is required. The optional app lock is off on a fresh installation. Reviewers can use the scanner and PDF tools without a supplied account. Some OCR/translation models or optional feature components may need to be installed before first use.\n\nVerify a fresh install on the actual Play build.\n\n## Content rating\n\nCategory: utility/productivity. The documented app does not supply violence, sexual content, profanity, drug or gambling content, an in-app social network, user-to-user messaging or location sharing. It processes user-selected documents and supports user-initiated Android sharing and external links from QR codes. Answer the exact live IARC questionnaire, including any user-content, external-link or purchasing questions, based on these distinctions. Do not promise a specific age rating or answer on behalf of the rating authority.\n\n## Health declaration\n\nOwner\'s requested answer: No health features. The project checklist describes a water reminder whose two actions dismiss the notice without tracking intake or history. Confirm the actual current reminder implementation and Google\'s live declaration scope before filing; do not add hydration tracking or health claims without reassessing. No Health Connect feature is documented.\n\n## Release gate\n\nThe docs can be reviewed now, but the exact release graph, full merged permission inventory, actual app access, notification behaviour, privacy policy synchronisation, store screenshots and live declarations remain verification tasks. Nothing has been submitted or published.\n'

SOURCES['docs/playstore-release/SCREENSHOT_SHOT_LIST_DRAFT.md'] = "# Play Store screenshot shot list — en-GB\n\nCapture the actual Play release build with `-Pscanpro.allFilesAccess=false`. Do not capture a sideload-only feature, developer overlay, unreleased OCR engine or unfinished PDF text-layer change. Use fictional, synthetic documents and names, not personal records. No screenshots have been captured in this review.\n\nUse a consistent 9:16 portrait layout (e.g. 1080 × 1920), high contrast, the same theme and readable UI. Use PNG or JPEG as accepted by the Console. Verify the current asset requirements, including tablet screenshots if applicable, at https://support.google.com/googleplay/android-developer/answer/9866151 before upload.\n\n| Order | Caption | Actual screen/action | Verification |\n|---|---|---|---|\n| 1 | Scan paper into PDFs | Camera view showing a fictional letter and a valid document outline | Capture works in the Play build. |\n| 2 | Make every page clearer | Scan review with crop and filter controls | Show the real corrected scan; do not fabricate a before/after result. |\n| 3 | Build multi-page documents | Review a three-page synthetic document | Page order and thumbnail previews are genuine. |\n| 4 | Recognise and copy text | OCR results on a clean fictional invoice | Download the required model first; verify text accuracy and real controls. |\n| 5 | Edit PDFs in one place | Tools screen, with merge, split and compress options | Only show enabled tools. |\n| 6 | Sign and annotate | Real PDF editor with a fictional signature | No actual identity or confidential data. |\n| 7 | Find documents quickly | Files or library screen with sample folders and search results | Do not imply all-files access; use the Play build's library or picker. |\n| 8 | Keep documents on your device | Settings page with optional app lock and backup controls | Avoid absolute claims about SDK telemetry or encryption of all storage. |\n\n## Foreground service demonstration (separate from listing screenshots)\n\nRecord the release build while initiating a large local PDF compression/export. Show the user initiating the task, leaving the app, the progress notification and its available cancel action, then the completed result. If cancellation is separately demonstrated, show the result of cancellation. Use fictional documents and confirm the current foreground-service implementation before recording. No video has been recorded.\n"

SOURCES['docs/playstore-release/STORE_LISTING_EN_GB_DRAFT.md'] = "# ScanPro Ultimate — en-GB store listing\n\nCopy prepared 5 December 2026. Confirm every feature against the exact Play release build before publishing. The copy deliberately avoids unverified performance claims and features that are still under development.\n\n## Title\n\nScanPro Ultimate: PDF Scanner\n\n## Short description\n\nScan documents, recognise text, edit PDFs and organise files on your phone.\n\n## Full description\n\nTurn paper documents into digital files with ScanPro Ultimate, a document scanner and PDF toolkit designed for everyday work, study and personal organisation.\n\nSCAN AND ENHANCE\nCapture documents, receipts, notes and book pages with your phone's camera. Adjust the crop, correct perspective, rotate pages and choose filters to make your scans easier to read. Combine multiple pages into a single document.\n\nRECOGNISE TEXT\nUse on-device optical character recognition (OCR) to turn printed text into text you can copy and search. Export scans as searchable PDFs when OCR is available. Recognition results depend on the image quality and selected language.\n\nWORK WITH PDFs\nCombine PDF files, split documents, reorder pages and compress files for easier sharing. Add signatures and annotations, or use the redaction tools to remove sensitive information. Check your finished document before sharing it.\n\nORGANISE YOUR DOCUMENTS\nKeep scans and imported documents in one place. Search your library, rename documents and organise them with folders and tags. Import and export using Android's file picker, and share files with the apps you choose.\n\nDESIGNED FOR PRIVACY\nNo ScanPro account is required. Document scanning, text recognition and document processing take place on your device. Optional app lock and encrypted backups help you protect your documents. Keep your backup password safe: it is needed to restore an encrypted backup.\n\nScanPro is designed to work offline once the necessary components are installed. Some recognition and translation models or optional features may need to be downloaded. Google SDKs may send technical usage and diagnostic information; scans and recognised document text are not sent to Google for processing. See the privacy policy for details.\n\nScan, edit and organise your documents in one Android app.\n"

EVIDENCE_EXAMPLE = {
    'schema': 1,
    'entries': [{
        'id': 'example-not-real', 'covers': ['module:group:artifact:resolved-version'],
        'disposition': 'shipped', 'name': 'Example only; replace this entry', 'version': 'exact version',
        'licence': 'SPDX or exact vendor terms', 'commercial': 'unknown',
        'obligations': 'pending', 'evidence': 'Pinned upstream source, artefact digest and reviewer',
        'notice': 'Actual copyright and required notice', 'textFiles': ['relative/path/to/full/licence.txt']
    }]
}
SOURCES['tools/licence-evidence.example.json'] = json.dumps(EVIDENCE_EXAMPLE, indent=2) + '\n'


def sha_stream(f):
    digest = hashlib.sha256()
    while True:
        b = f.read(1024 * 1024)
        if not b:
            return digest.hexdigest()
        digest.update(b)


def sha_file(p):
    with p.open('rb') as f:
        return sha_stream(f)


def write_new(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    # Never overwrite existing files, including a previous generated pack.
    with path.open('x', encoding='utf-8', newline='\n') as f:
        f.write(data)


def out_dir(path, repo=None):
    p = Path(path).expanduser().resolve()
    if repo and (p == repo or repo in p.parents):
        raise ValueError('Output must be outside the repository')
    for parent in (p, *p.parents):
        if (parent / '.git').exists():
            raise ValueError('Output must be outside all Git working trees')
    if p.exists() and (not p.is_dir() or any(p.iterdir())):
        raise ValueError('Output directory must be new or empty: ' + str(p))
    p.mkdir(parents=True, exist_ok=True)
    return p


def git(repo, *args):
    return subprocess.check_output(['git', '-C', str(repo), *args], text=True).strip()


def repo_check(path):
    repo = Path(path).expanduser().resolve()
    if Path(git(repo, 'rev-parse', '--show-toplevel')).resolve() != repo:
        raise ValueError('Pass the root of the ScanPro checkout')
    if git(repo, 'branch', '--show-current') != BRANCH:
        raise ValueError('Wrong branch; this tool will not switch branches')
    remote = git(repo, 'remote', 'get-url', 'origin')
    if not re.fullmatch(r'(https://github\.com/|git@github\.com:|ssh://git@github\.com/)sharkshinny-star/ScanProUltimate(?:\.git)?/?', remote, re.I):
        raise ValueError('Unexpected origin; verify checkout identity')
    for name in ['AGENTS.md', 'CLAUDE.md', 'AGENT_HANDOFF.md', 'AGENT_COORDINATION.md', 'AUDIT_FINDINGS.md']:
        if not (repo / name).is_file():
            raise ValueError('Missing required repository instructions: ' + name)
    return repo


def emit(args):
    dest = out_dir(args.out)
    for path, source in SOURCES.items():
        write_new(dest / path, source)
    print(f'Generated {len(SOURCES)} candidate files at {dest}. No repository changes.')
    print('Read READ_FIRST.md before copying any file into your checkout.')


def is_asset_candidate(filename):
    lower = filename.lower()
    return (re.search(r'(^|/)(assets|lib|res/font|res/raw)/', lower) is not None or
            lower.endswith(('.so', '.ttf', '.otf', '.tflite', '.onnx', '.ncnn.bin', '.ncnn.param', '.traineddata', '.litertlm', '.task')))


def inspect_package(path):
    package_hash = sha_file(path)
    rows = []
    with zipfile.ZipFile(path) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            candidate = is_asset_candidate(info.filename)
            with z.open(info) as f:
                digest = sha_stream(f)
            rows.append({'name': info.filename, 'bytes': info.file_size, 'sha256': digest,
                         'requiresAssetReview': candidate,
                         'id': f'asset:{info.filename}:{digest}' if candidate else None})
    return {'file': str(path), 'sha256': package_hash, 'entries': rows}


def inventory(args):
    repo = repo_check(args.repo)
    if not args.confirm_coordination:
        raise ValueError('Read rules and claim Gradle slot first; then pass --confirm-coordination')
    dest = out_dir(args.out, repo)
    init = dest / 'release-inventory.init.gradle'
    write_new(init, SOURCES['tools/release-inventory.init.gradle'])
    graph = dest / 'resolved-runtime.json'
    cmd = ['./gradlew', '-I', str(init), 'scanproAuditReleaseInventory',
           '-Pscanpro.allFilesAccess=false', '-Dorg.gradle.jvmargs=-Xmx3g', '--max-workers=2',
           '-Pscanpro.auditOutput=' + str(graph)]
    if args.offline:
        cmd.append('--offline')
    commit = git(repo, 'rev-parse', 'HEAD')
    dirty = git(repo, 'status', '--porcelain')
    with (dest / 'gradle.log').open('x', encoding='utf-8') as log:
        result = subprocess.run(cmd, cwd=repo, stdout=log, stderr=subprocess.STDOUT, check=False)
    if result.returncode:
        raise RuntimeError(f'Gradle failed ({result.returncode}); see {dest / "gradle.log"}; no inventory claimed')
    if git(repo, 'rev-parse', 'HEAD') != commit or git(repo, 'status', '--porcelain') != dirty:
        raise RuntimeError('Checkout changed while inventory ran; discard results and coordinate')
    runtime = json.loads(graph.read_text(encoding='utf-8'))
    required = set()
    for r in runtime:
        if r['kind'] == 'module':
            required.add('module:' + r['id'])
        else:
            p = Path(r['path'])
            if p.is_file():
                r['sha256'] = sha_file(p)
                if not r['external'] and not r['projectComponent']:
                    required.add(f'local:{p.name}:{r["sha256"]}')
            elif not r['projectComponent']:
                raise RuntimeError('Uninspectable resolved artifact: ' + str(p))
    packages = [inspect_package(Path(a).expanduser().resolve()) for a in args.artifact]
    for package in packages:
        required.update(r['id'] for r in package['entries'] if r['requiresAssetReview'])
    report = {'schema': 1, 'branch': BRANCH, 'commit': commit, 'dirtyCheckout': bool(dirty),
              'variant': 'Play release (-Pscanpro.allFilesAccess=false)',
              'runtime': runtime, 'packages': packages, 'requiredCoverage': sorted(required),
              'limitations': ['Conservative runtime graph, not proof every module survives R8.',
                              'Supply all release split APKs or the full AAB.',
                              'Inspect vendor/embedded subcomponents and manifest independently.',
                              'Rebuild and compare the final release after adding notices.']}
    write_new(dest / 'inventory.json', json.dumps(report, indent=2, ensure_ascii=False) + '\n')
    print(f'Resolved inventory: {sum(r["kind"] == "module" for r in runtime)} module rows; {len(required)} unique items to classify.')
    print('No commercial licence clearance inferred. Output is local evidence, not a release approval.')


def required_string(row, key):
    val = row.get(key)
    if not isinstance(val, str) or not val.strip():
        raise ValueError(f'{row.get("id", "entry")}: missing {key}')
    return val.strip()


def compile_catalog(report, evidence, evidence_dir):
    if report.get('schema') != 1 or evidence.get('schema') != 1:
        raise ValueError('Unknown schema')
    if not report.get('packages'):
        raise ValueError('No actual release artifact was inspected')
    if report.get('dirtyCheckout'):
        raise ValueError('Release provenance requires a clean checkout; rerun after coordination')
    required = set(report['requiredCoverage'])
    if not required:
        raise ValueError('Empty inventory')
    covered = set()
    ids = set()
    published = []
    for row in evidence['entries']:
        key = required_string(row, 'id')
        if key in ids:
            raise ValueError('Duplicate licence ID: ' + key)
        ids.add(key)
        proof = required_string(row, 'evidence')
        covers = row.get('covers')
        if not isinstance(covers, list) or not all(isinstance(c, str) and c for c in covers):
            raise ValueError('covers must be a list of explicit inventory identifiers')
        unknown = set(covers) - required
        if unknown:
            raise ValueError('Unknown inventory items: ' + ', '.join(sorted(unknown)))
        if covered.intersection(covers) or len(set(covers)) != len(covers):
            raise ValueError('Duplicate inventory coverage: ' + key)
        covered.update(covers)
        disposition = row.get('disposition')
        if disposition in ('not_shipped', 'first_party'):
            if not covers:
                raise ValueError('Non-shipped/first-party entries must identify inventory items')
            if disposition == 'not_shipped' and any(c.startswith('asset:') for c in covers):
                raise ValueError('An asset found in the release artifact cannot be not_shipped')
            if disposition == 'first_party' and any(c.startswith('module:') for c in covers):
                raise ValueError('External resolved modules cannot be first_party')
            continue
        if disposition != 'shipped':
            raise ValueError('Unresolved disposition: ' + key)
        licence = required_string(row, 'licence')
        # Explicitly fail closed for restricted or unknown terms. Separate licence grants need their own review.
        if row.get('commercial') != 'allowed' or row.get('obligations') != 'cleared':
            raise ValueError('Uncleared commercial rights/obligations: ' + key)
        if re.search(r'(?i)(CC[- ]BY[- ]NC|non[- ]commercial|research[- ]only|research use only|unknown|unlicensed)', licence):
            raise ValueError('Restricted or unknown licence: ' + key)
        files = row.get('textFiles')
        if not isinstance(files, list) or not files:
            raise ValueError('Full licence text files are required: ' + key)
        texts = []
        for filename in files:
            path = (evidence_dir / filename).resolve()
            if evidence_dir not in path.parents or not path.is_file():
                raise ValueError('Licence text must be inside evidence directory: ' + str(path))
            text = path.read_text(encoding='utf-8')
            if len(text.strip()) < 100 or text.strip().startswith(('https://', 'http://')):
                raise ValueError('Licence text appears incomplete: ' + str(path))
            texts.append(text)
        published.append({'id': key, 'name': required_string(row, 'name'),
                          'version': required_string(row, 'version'), 'licence': licence,
                          'notice': required_string(row, 'notice'), 'fullTexts': texts, 'evidence': proof})
    missing = required - covered
    if missing:
        raise ValueError(f'{len(missing)} items need classification: ' + ', '.join(sorted(missing)[:12]))
    if not published:
        raise ValueError('No third-party licences; check classifications')
    published.sort(key=lambda r: (r['name'].casefold(), r['id']))
    return {'schema': 1, 'sourceCommit': report['commit'], 'entries': published}


def catalog(args):
    ipath = Path(args.inventory).expanduser().resolve()
    epath = Path(args.evidence).expanduser().resolve()
    report = json.loads(ipath.read_text(encoding='utf-8'))
    evidence = json.loads(epath.read_text(encoding='utf-8'))
    compiled = compile_catalog(report, evidence, epath.parent)
    dest = out_dir(args.out)
    write_new(dest / 'app/src/main/assets/third_party/licence_catalog.json',
              json.dumps(compiled, indent=2, ensure_ascii=False) + '\n')
    md = ['# Third-party notices', '', 'Resolved-source commit: `' + report['commit'] + '`.',
          'Based on reviewed evidence; inspect the final rebuilt release separately.',
          'Full licence texts are also available offline in the app.', '']
    for row in compiled['entries']:
        md += [f'## {row["name"]} — {row["version"]}', '', '**Licence:** ' + row['licence'], '',
               row['notice'], '', 'Provenance: ' + row['evidence'], '']
        for text in row['fullTexts']:
            md += [text, '']
    write_new(dest / 'THIRD_PARTY_NOTICES.md', '\n'.join(md))
    print(f'Generated notices for {len(compiled["entries"])} reviewed entries. Independent release review remains required.')


class BundleTests(unittest.TestCase):
    def test_asset_filter(self):
        for p in ['base/assets/ocr/model.bin', 'split/lib/arm64-v8a/x.so', 'res/font/manrope.ttf', 'res/raw/model']:
            self.assertTrue(is_asset_candidate(p))
        self.assertFalse(is_asset_candidate('base/dex/classes.dex'))

    def test_zip_inventory(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / 'demo.aab'
            with zipfile.ZipFile(p, 'w') as z:
                z.writestr('base/assets/model.bin', b'test-only synthetic bytes')
                z.writestr('base/dex/classes.dex', b'test-only')
            rows = inspect_package(p)['entries']
            self.assertEqual(2, len(rows))
            self.assertTrue(rows[0]['id'].startswith('asset:base/assets/model.bin:'))
            self.assertIsNone(rows[1]['id'])

    def test_no_overwrite(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / 'one'
            write_new(p, 'original')
            with self.assertRaises(FileExistsError):
                write_new(p, 'other')
            self.assertEqual('original', p.read_text())

    def test_catalog_success_and_fail_closed(self):
        # Synthetic evidence, never shipped or used as a real licence.
        with tempfile.TemporaryDirectory() as d:
            directory = Path(d)
            (directory / 'test.txt').write_text('Synthetic unit-test text only. ' * 8)
            item = 'module:test:example:1'
            report = {'schema': 1, 'commit': 'test', 'packages': [{'file': 'test'}], 'requiredCoverage': [item]}
            row = {'id': 'test', 'covers': [item], 'disposition': 'shipped', 'name': 'Test library',
                   'version': '1', 'licence': 'Test', 'commercial': 'allowed', 'obligations': 'cleared',
                   'evidence': 'Synthetic fixture only', 'notice': 'Synthetic notice', 'textFiles': ['test.txt']}
            compiled = compile_catalog(report, {'schema': 1, 'entries': [row]}, directory)
            self.assertEqual('Test library', compiled['entries'][0]['name'])
            for bad in [dict(row, commercial='unknown'), dict(row, licence='CC-BY-NC-4.0'),
                        dict(row, obligations='pending'), dict(row, covers=[]), dict(row, textFiles=['../escape'])]:
                with self.assertRaises(ValueError):
                    compile_catalog(report, {'schema': 1, 'entries': [bad]}, directory)

    def test_listing_limits(self):
        path = 'docs/playstore-release/STORE_LISTING_EN_GB_DRAFT.md'
        text = SOURCES[path]
        title = text.split('## Title\n', 1)[1].split('## Short description', 1)[0].strip()
        short = text.split('## Short description\n', 1)[1].split('## Full description', 1)[0].strip()
        full = text.split('## Full description\n', 1)[1].split('\n## ', 1)[0].strip()
        self.assertLessEqual(len(title), 30)
        self.assertLessEqual(len(short), 80)
        self.assertLessEqual(len(full), 4000)


# ---- V2: offline quality laboratory and independent runtime candidates ----
import math
import random
import statistics
import unicodedata
from collections import defaultdict

QUALITY_VERSION = '2.0'
SOURCES['READ_FIRST.md'] += '''\n## V2 quality laboratory (read docs/quality/QUALITY_LAB.md)
This superset preserves the A-D candidates and adds independently reviewable quality
utilities. They are NOT permission to introduce features during a release freeze.
Use an external private corpus and the quality-lock / quality-score commands.
No benchmark results are bundled. Proposed thresholds are engineering targets,
not industry rankings. Obtain approval and benchmark before enabling any runtime code.
'''

SECURITY_SURFACES = ('pdf_text', 'pdf_objects', 'pdf_raster', 'search_index',
                     'derived_intelligence', 'share_export', 'stale_export', 'cache')
QUALITY_KINDS = ('ocr', 'document', 'blank', 'capture', 'dewarp', 'pdf', 'security', 'stress')
SCRIPTS_WITH_WORDS = {'Latin', 'Devanagari', 'Cyrillic', 'Arabic', 'Greek', 'Kannada', 'Tamil', 'Telugu'}


def qrequire(condition, message):
    if not condition:
        raise ValueError(message)


def qnumber(x, label, lower=0, upper=None):
    qrequire(type(x) in (int, float) and math.isfinite(x) and x >= lower and
             (upper is None or x <= upper), 'Invalid numeric value: ' + label)
    return float(x)


def qint(x, label, lower=0, upper=1000000):
    qrequire(type(x) is int and lower <= x <= upper, 'Invalid integer: ' + label)
    return x


def qid(x):
    qrequire(isinstance(x, str) and re.fullmatch(r'[A-Za-z0-9_.-]{1,100}', x), 'Invalid identifier')
    return x


def qhash(x):
    qrequire(isinstance(x, str) and re.fullmatch(r'[0-9a-f]{64}', x), 'Missing/invalid SHA-256')
    return x


def canonical_hash(obj):
    return hashlib.sha256(json.dumps(obj, sort_keys=True, ensure_ascii=False,
                                     allow_nan=False, separators=(',', ':')).encode('utf-8')).hexdigest()


def read_json(path):
    def pairs(items):
        obj = {}
        for k, v in items:
            qrequire(k not in obj, 'Duplicate JSON key: ' + k)
            obj[k] = v
        return obj
    def reject(value):
        raise ValueError('Non-finite JSON: ' + value)
    return json.loads(Path(path).read_text(encoding='utf-8'), object_pairs_hook=pairs,
                      parse_constant=reject)


def local_file(root, rel):
    root = Path(root).resolve()
    qrequire(isinstance(rel, str) and rel and not Path(rel).is_absolute(), 'Expected relative local file')
    p = (root / rel).resolve()
    qrequire(root in p.parents and p.is_file(), 'Input outside corpus or missing')
    return p


def nfc(text):
    qrequire(isinstance(text, str) and len(text) <= 100000, 'Invalid or oversized text')
    return unicodedata.normalize('NFC', text)


def edit_distance(a, b):
    # Exact Levenshtein with bounded work and O(min(m,n)) space. No silent clipping.
    start = 0
    while start < min(len(a), len(b)) and a[start] == b[start]:
        start += 1
    a, b = a[start:], b[start:]
    end = 0
    while end < min(len(a), len(b)) and a[-end-1] == b[-end-1]:
        end += 1
    if end:
        a, b = a[:-end], b[:-end]
    if len(a) < len(b):
        a, b = b, a
    qrequire(len(a) * len(b) <= 25000000, 'Text comparison exceeds work budget; use labelled page/line fixtures')
    prev = list(range(len(b)+1))
    for i, x in enumerate(a, 1):
        row = [i]
        for j, y in enumerate(b, 1):
            row.append(min(row[-1]+1, prev[j]+1, prev[j-1]+(x != y)))
        prev = row
    return prev[-1]


def text_metrics(truth, result, script):
    a, b = nfc(truth), nfc(result)
    qrequire(bool(a), 'OCR ground truth is empty; use a blank fixture')
    out = {'cer': edit_distance(a, b)/len(a)}
    # Code-point CER: NFC only. Do not claim grapheme-cluster CER or use WER for CJK.
    if script in SCRIPTS_WITH_WORDS:
        a, b = a.split(), b.split()
        qrequire(bool(a), 'No words in OCR ground truth')
        out['wer'] = edit_distance(a, b)/len(a)
    return out


def point(p):
    qrequire(isinstance(p, list) and len(p) == 2, 'Expected [x,y]')
    return tuple(qnumber(v, 'normalised point', upper=1) for v in p)


def cross(a, b, c):
    return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])


def quad(q):
    qrequire(isinstance(q, list) and len(q) == 4, 'Expected TL,TR,BR,BL')
    p = [point(v) for v in q]
    qrequire(all(cross(p[i], p[(i+1)%4], p[(i+2)%4]) > 1e-9 for i in range(4)),
             'Invalid/non-convex/incorrectly ordered quadrilateral')
    return p


def polygon_area(p):
    return abs(sum(a[0]*b[1]-a[1]*b[0] for a,b in zip(p,p[1:]+p[:1])))/2 if p else 0


def quad_iou(a, b):
    # Convex polygon intersection (Sutherland-Hodgman), clockwise in y-down coordinates.
    output = a[:]
    for c,d in zip(b,b[1:]+b[:1]):
        old, output = output, []
        if not old:
            break
        s = old[-1]
        for e in old:
            sc, ec = cross(c,d,s), cross(c,d,e)
            if (sc >= 0) != (ec >= 0):
                t = sc/(sc-ec)
                output.append((s[0]+t*(e[0]-s[0]), s[1]+t*(e[1]-s[1])))
            if ec >= 0:
                output.append(e)
            s = e
    inter = polygon_area(output)
    return min(1., max(0., inter/(polygon_area(a)+polygon_area(b)-inter)))


def box(v):
    qrequire(isinstance(v, list) and len(v) == 4, 'Expected normalised L,T,R,B')
    b = [qnumber(x, 'box coordinate', upper=1) for x in v]
    qrequire(b[0] < b[2] and b[1] < b[3], 'Degenerate box')
    return b


def pdf_words(words):
    qrequire(isinstance(words, list), 'Missing PDF word sequence')
    return [(nfc(w['text']), box(w['box'])) for w in words]


def case_truth(case):
    qid(case['id']); qid(case['source_id']); qid(case['script']); qid(case['condition'])
    k, t = case['kind'], case['truth']
    qrequire(k in QUALITY_KINDS and isinstance(t, dict), 'Unknown benchmark kind')
    if k == 'ocr':
        qrequire(bool(nfc(t['text']).strip()), 'Missing OCR reference')
        for v in t.get('fields', {}).values():
            nfc(v)
    elif k == 'document':
        quad(t['quad']); qint(t['width'], 'width', 1, 100000); qint(t['height'], 'height', 1, 100000)
    elif k == 'pdf':
        qrequire(bool(pdf_words(t['words'])), 'PDF reference requires positioned words')
    elif k == 'dewarp':
        qint(t['line_count'], 'line count', 1, 1000)
    elif k == 'capture':
        qrequire(type(t['should_capture']) is bool, 'Capture ground truth missing')
    elif k == 'stress':
        qint(t['pages'], 'page count', 100, 10000)
    elif k == 'security':
        qrequire(isinstance(t['canaries'], list) and bool(t['canaries']) and
                 all(len(nfc(s)) >= 8 for s in t['canaries']), 'Use unique synthetic redaction canaries')


def lock_corpus(manifest, root, already_locked=False):
    qrequire(manifest['schema'] == 2 and isinstance(manifest['cases'], list) and manifest['cases'], 'Invalid corpus schema')
    qid(manifest['corpus_id']); seen = set(); digest_cache = {}
    for c in manifest['cases']:
        case_truth(c)
        qrequire(c['id'] not in seen, 'Duplicate case ID'); seen.add(c['id'])
        # Keep licence/consent attestations in the local manifest, not output reports.
        qrequire(isinstance(c['rights'], str) and bool(c['rights'].strip()), 'Missing corpus rights evidence')
        p = local_file(root, c['input'])
        if p not in digest_cache:
            digest_cache[p] = sha_file(p)
        digest = digest_cache[p]
        if already_locked or 'sha256' in c:
            qrequire(qhash(c['sha256']) == digest, 'Corpus bytes changed: ' + c['id'])
        c['sha256'] = digest
    # Identical bytes cannot inflate independent source counts.
    sources = {}
    for c in manifest['cases']:
        prior = sources.setdefault(c['sha256'], c['source_id'])
        qrequire(prior == c['source_id'], 'Identical file bytes assigned different source IDs')
    return manifest


def score_case(c, r):
    k, t = c['kind'], c['truth']
    m = {'latency_ms': qnumber(r['latency_ms'], 'latency', lower=0.000001, upper=86400000),
         'peak_pss_mib': qnumber(r['peak_pss_mib'], 'peak PSS', lower=0.000001, upper=100000)}
    qrequire(r['status'] in ('ok', 'error', 'cancelled', 'crash', 'anr', 'oom'), 'Invalid run status')
    m['failure'] = float(r['status'] != 'ok')
    if r['status'] != 'ok':
        return m  # global zero-failure gate still rejects; never score as a perfect result
    o = r['output']
    if k == 'ocr':
        m.update(text_metrics(t['text'], o['text'], c['script']))
        if t.get('fields'):
            values = o['fields']
            m['field_error'] = sum(key not in values or nfc(values[key]) != nfc(val)
                                   for key,val in t['fields'].items())/len(t['fields'])
    elif k == 'document':
        # A malformed result is an invalid detection, not a skipped fixture.
        try:
            b = quad(o['quad'])
        except (ValueError, TypeError):
            b = None
        a = quad(t['quad']); w,h = t['width'],t['height']
        m['miss'] = float(b is None)
        m['iou_loss'] = 1 - quad_iou(a,b) if b else 1.
        m['corner_error'] = (sum(math.hypot((x-u)*w,(y-v)*h) for (x,y),(u,v) in zip(a,b)) /
                             (4*math.hypot(w,h))) if b else 1.
    elif k == 'blank':
        m['false_detection'] = float(o['quad'] is not None)
        m['false_capture'] = float(qint(o['capture_count'], 'capture count') != 0)
    elif k == 'capture':
        count = qint(o['capture_count'], 'capture count')
        m['capture_error'] = float(count != int(t['should_capture']))
        m['moving_capture'] = float(qint(o['moving_captures'], 'moving captures') != 0)
        if t['should_capture'] and count:
            m['stable_to_capture_ms'] = qnumber(o['stable_to_capture_ms'], 'stable capture time')
    elif k == 'dewarp':
        lines = o['lines']
        qrequire(isinstance(lines,list), 'Missing independent output line measurements')
        m['line_count_error'] = float(len(lines) != t['line_count'])
        deviations = []
        for line in lines:
            qrequire(len(line) >= 3, 'Use at least three traced points per line')
            pts = [point(p) for p in line]
            qrequire(max(p[0] for p in pts)-min(p[0] for p in pts) >= .3, 'Trace at least 30% of page width')
            # Enforce horizontal straightness, not just low residual after fitting a sloping line.
            deviations.append(max(p[1] for p in pts)-min(p[1] for p in pts))
        m['line_deviation'] = max(deviations, default=1.) if not m['line_count_error'] else 1.
    elif k == 'pdf':
        a,b = pdf_words(t['words']), pdf_words(o['words'])
        m['pdf_text_error'] = float([x for x,_ in a] != [x for x,_ in b])
        m['pdf_box_error'] = (max((abs(x-y) for (_,aa),(_,bb) in zip(a,b) for x,y in zip(aa,bb)), default=1.)
                              if not m['pdf_text_error'] else 1.)
        qrequire(type(o['all_text_invisible']) is bool, 'Missing independent rendering-mode inspection')
        m['visible_text_error'] = float(not o['all_text_invisible'])
    elif k == 'security':
        checks = o['checks']
        qrequire(set(checks) == set(SECURITY_SURFACES) and all(type(v) is bool for v in checks.values()),
                 'All independent security surfaces must be checked')
        # True means the adapter found a leak. Evidence must include actual extraction/object/raster checks.
        observed = nfc(o['observed_text'])
        m['security_failure'] = float(any(checks.values()) or any(nfc(v) in observed for v in t['canaries']))
    elif k == 'stress':
        m['stress_failure'] = float(qint(o['completed_pages'], 'completed pages') != t['pages'] or
                                    o['integrity_ok'] is not True)
    return m


def quantile(values, q):
    # Conservative nearest-rank quantile (no interpolated synthetic timings).
    values = sorted(values)
    return values[max(0, math.ceil(q*len(values))-1)]


def aggregate(values, stat):
    if not values:
        return None
    if stat == 'mean': return statistics.fmean(values)
    if stat == 'p50': return quantile(values,.5)
    if stat == 'p95': return quantile(values,.95)
    if stat == 'max': return max(values)
    raise ValueError('Unknown aggregate')


def rule(kind, script, condition, n, **limits):
    return {'kind':kind, 'script':script, 'condition':condition, 'min_sources':n,
            'limits': {k.replace('__', ':'): v for k,v in limits.items()}}


# Default proposed targets, not measured values. Adjust via reviewed policy, recorded by hash.
QUALITY_POLICY = {'schema':2, 'name':'ScanPro proposed premium release gate v2',
    'device_classes':['low_mid','mainstream','flagship','large_screen'], 'min_repeats':3,
    'rules': [
        rule('ocr','Latin','clean',100,cer__mean=.01,cer__p95=.035,wer__mean=.03,wer__p95=.10),
        rule('ocr','Latin','challenging',100,cer__mean=.045,wer__mean=.12),
        *[rule('ocr',s,'clean',50,cer__mean=.04,cer__p95=.12) for s in ('Devanagari','Chinese','Japanese','Korean')],
        rule('ocr','Latin','structured',50,cer__mean=.025,field_error__mean=.02),
        rule('document','*','clean',100,miss__mean=.01,corner_error__p50=.0075,corner_error__p95=.025,iou_loss__p95=.08),
        rule('document','*','challenging',100,miss__mean=.05,corner_error__p50=.015,corner_error__p95=.065),
        rule('blank','*','*',150,false_detection__mean=.01,false_capture__max=0),
        rule('capture','*','stable',30,capture_error__max=0,moving_capture__max=0,stable_to_capture_ms__p95=1400),
        rule('capture','*','unstable',30,capture_error__max=0,moving_capture__max=0),
        rule('dewarp','*','*',50,line_deviation__max=.01,line_count_error__max=0),
        *[rule('pdf',s,'*',30,pdf_text_error__max=0,pdf_box_error__max=.01,visible_text_error__max=0)
          for s in ('Latin','Devanagari','Chinese','Japanese','Korean')],
        rule('security','*','*',50,security_failure__max=0),
        rule('stress','*','*',5,stress_failure__max=0),
    ],
    'latency_by_class': {'low_mid': {'ocr':5000,'document':160,'pdf':5000},
        'mainstream':{'ocr':2500,'document':100,'pdf':2500},
        'flagship':{'ocr':1500,'document':65,'pdf':1500}, 'large_screen':{'ocr':3000,'document':120,'pdf':3000}},
    'pss_mib_by_class': {'low_mid':350,'mainstream':500,'flagship':650,'large_screen':650},
    'regression': {'cer_absolute':.003,'wer_absolute':.01,'corner_error_absolute':.003,
                   'latency_relative':.10,'pss_relative':.10},
    'bootstrap_samples':1000}


def run_scores(run, manifest, evidence_root):
    qrequire(run['schema'] == 2 and run['corpus_sha256'] == canonical_hash(manifest), 'Run uses different corpus')
    qrequire(re.fullmatch(r'[0-9a-f]{40,64}',run['commit']) is not None, 'Pin the exact source commit')
    qhash(run['artifact_sha256']); qid(run['engine']); qid(run['protocol_id'])
    qrequire(isinstance(run['settings'],dict) and run['settings'], 'Record benchmark settings')
    repeats = qint(run['repeats'], 'repeats', 1, 30)
    devices = run['devices']; qrequire(isinstance(devices, dict) and devices, 'Missing devices')
    for key, d in devices.items():
        qid(key)
        qrequire(d['class'] in QUALITY_POLICY['device_classes'], 'Unknown device class')
        for field in ('model','android','abi','ram_mib','camera_resolution','thermal_protocol'):
            qrequire(field in d and d[field] not in (None,''), 'Missing device metadata: ' + field)
    cases = {c['id']:c for c in manifest['cases']}
    qrequire(len(devices)*len(cases)*repeats <= 250000, 'Run exceeds row budget')
    expected = {(d,c,i) for d in devices for c in cases for i in range(repeats)}
    scores = {}; cache = {}
    for r in run['rows']:
        key = (r['device'],r['case'],qint(r['repeat'],'repeat',0,29))
        qrequire(key in expected and key not in scores, 'Unexpected or duplicate measurement')
        p = local_file(evidence_root,r['evidence']['path'])
        if p not in cache:
            cache[p] = sha_file(p)
        qrequire(cache[p] == qhash(r['evidence']['sha256']), 'Evidence bytes changed')
        scores[key] = score_case(cases[r['case']],r)
    qrequire(set(scores) == expected, 'Incomplete run: missing ' + str(len(expected-set(scores))) + ' measurements')
    return scores


def paired_upper(deltas, samples):
    # Cluster bootstrap over source documents, deterministic and independent of repeat count.
    # Upper 95th percentile of the paired mean change; not a proof of generalisation.
    rng = random.Random(20261205)
    qrequire(len(deltas) >= 2, 'Need multiple independent sources for comparison')
    estimates = [statistics.fmean(rng.choice(deltas) for _ in deltas) for _ in range(samples)]
    return quantile(estimates,.95)


def matches(c, r):
    return all(r[k] == '*' or r[k] == c[k] for k in ('kind','script','condition'))


def make_quality_report(manifest, candidate, baseline, cs, bs, policy):
    qrequire(policy['schema'] == 2 and bool(policy['rules']), 'Invalid quality policy')
    qrequire(all(candidate[k] == baseline[k] for k in ('devices','repeats','protocol_id','settings')),
             'Paired comparison requires identical device metadata, repeats, protocol and run settings')
    qrequire(set(cs) == set(bs), 'Unpaired results')
    cases = {c['id']:c for c in manifest['cases']}; gates=[]; summaries=[]
    def gate(name, actual, limit, ok):
        gates.append({'name':name,'actual':actual,'limit':limit,'pass':bool(ok)})
    uncovered = sum(not any(matches(c,r) for r in policy['rules']) for c in cases.values())
    gate('cases outside policy strata',uncovered,0,uncovered==0)
    classes = {d['class'] for d in candidate['devices'].values()}
    gate('device coverage', sorted(classes), policy['device_classes'], set(policy['device_classes']) <= classes)
    gate('repeat count', candidate['repeats'], policy['min_repeats'], candidate['repeats'] >= policy['min_repeats'])
    for run,label in ((candidate,'candidate'),(baseline,'baseline')):
        # Metadata is an attestation; the report is never independent release approval.
        ready = run.get('physical_device') is True and run.get('release_build') is True and run.get('synthetic_demo') is False
        gate(label+' measurement provenance attestation',ready,True,ready)
    gate('candidate failed operations',sum(x['failure'] for x in cs.values()),0,not any(x['failure'] for x in cs.values()))
    gate('baseline failed operations',sum(x['failure'] for x in bs.values()),0,not any(x['failure'] for x in bs.values()))
    for dev, info in candidate['devices'].items():
        for rule_ in policy['rules']:
            label = '/'.join([dev,rule_['kind'],rule_['script'],rule_['condition']])
            keys = [key for key in cs if key[0] == dev and matches(cases[key[1]],rule_)]
            n = len({cases[k[1]]['source_id'] for k in keys})
            minimum = qint(rule_['min_sources'],'min sources',2,100000)
            gate(label+' independent sources',n,minimum,n >= minimum)
            for spec,limit in rule_['limits'].items():
                metric,stat = spec.split(':')
                vals = [cs[k][metric] for k in keys if metric in cs[k]]
                # Stable capture latency absent on failed captures: capture-error gate also fails.
                complete = len(vals) == len(keys) and bool(keys)
                value = aggregate(vals,stat)
                gate(label+' '+spec,value,limit,complete and value is not None and value <= qnumber(limit,'limit'))
            # Compare accuracy and resources without allowing aggregate improvements to mask regressions.
            for metric in ('cer','wer','corner_error','latency_ms','peak_pss_mib'):
                pairs = [k for k in keys if metric in cs[k] and metric in bs[k]]
                if not pairs:
                    continue
                grouped = defaultdict(list)
                for k in pairs:
                    x,y = cs[k][metric],bs[k][metric]
                    if metric in ('latency_ms','peak_pss_mib'):
                        if y <= 0:
                            continue
                        delta = (x-y)/y
                    else:
                        delta = x-y
                    grouped[cases[k[1]]['source_id']].append(delta)
                deltas = [statistics.fmean(grouped[s]) for s in sorted(grouped)]
                cap = policy['regression'][{'cer':'cer_absolute','wer':'wer_absolute','corner_error':'corner_error_absolute',
                                            'latency_ms':'latency_relative','peak_pss_mib':'pss_relative'}[metric]]
                upper = paired_upper(deltas,qint(policy['bootstrap_samples'],'bootstrap samples',100,10000)) if len(deltas)>=2 else None
                gate(label+' paired '+metric+' upper95',upper,cap,upper is not None and len(pairs)==len(keys) and
                     len(deltas)==n and upper <= qnumber(cap,'regression budget'))
            summaries.append({'stratum':label,'sources':n,'measurements':len(keys)})
        for kind,limit in policy['latency_by_class'][info['class']].items():
            vals = [m['latency_ms'] for k,m in cs.items() if k[0]==dev and cases[k[1]]['kind']==kind]
            v = aggregate(vals,'p95'); gate(dev+'/'+kind+' p95 latency (ms)',v,limit,v is not None and v<=limit)
        pss = max(m['peak_pss_mib'] for k,m in cs.items() if k[0]==dev)
        lim = policy['pss_mib_by_class'][info['class']]; gate(dev+' peak PSS MiB',pss,lim,pss<=lim)
    # No raw OCR, document paths, canary values, or evidence contents in this summary.
    return {'schema':2,'quality_version':QUALITY_VERSION,'policy_sha256':canonical_hash(policy),
            'default_policy':canonical_hash(policy)==canonical_hash(QUALITY_POLICY),
            'corpus_sha256':canonical_hash(manifest),'candidate_commit':candidate['commit'],
            'baseline_commit':baseline['commit'],'candidate_artifact_sha256':candidate['artifact_sha256'],
            'baseline_artifact_sha256':baseline['artifact_sha256'], 'gates':gates,'strata':summaries,
            'meets_numeric_gates':all(g['pass'] for g in gates),
            'release_approved':False,'note':'Computed from supplied local measurements and evidence hashes; independent Android, licence, security and coordinator review required.'}


def quality_lock(args):
    manifest = lock_corpus(read_json(args.manifest),args.corpus)
    dest = out_dir(args.out)
    write_new(dest/'corpus.lock.json',json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
    print('Locked',len(manifest['cases']),'cases. Corpus SHA-256:',canonical_hash(manifest))


def quality_score(args):
    manifest = lock_corpus(read_json(args.manifest),args.corpus,True)
    candidate, baseline = read_json(args.candidate),read_json(args.baseline)
    for run,artifact in ((candidate,args.candidate_artifact),(baseline,args.baseline_artifact)):
        qrequire(sha_file(Path(artifact))==qhash(run['artifact_sha256']),'Measured artifact hash mismatch')
    cs = run_scores(candidate,manifest,args.candidate_evidence)
    bs = run_scores(baseline,manifest,args.baseline_evidence)
    policy = read_json(args.policy) if args.policy else QUALITY_POLICY
    report = make_quality_report(manifest,candidate,baseline,cs,bs,policy)
    dest = out_dir(args.out)
    write_new(dest/'quality-report.json',json.dumps(report,indent=2,ensure_ascii=False,allow_nan=False)+'\n')
    failed = [g for g in report['gates'] if not g['pass']]
    print(f'{len(report["gates"])-len(failed)}/{len(report["gates"])} numeric/evidence gates met; {len(failed)} not met.')
    print('Independent release approval is always required. Full gate details in quality-report.json.')
    return 0 if not failed else 2

SOURCES['docs/quality/premium-policy.json'] = json.dumps(QUALITY_POLICY, indent=2)+'\n'

SOURCES['app/src/main/java/com/example/scanpro/quality/QualityPrimitives.kt'] = r'''package com.example.scanpro.quality

import kotlin.math.floor
import kotlin.math.sqrt

/** Half-open source-pixel coordinates; all tiles refer to the same final upright raster. */
internal data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    init { require(left >= 0 && top >= 0 && right > left && bottom > top) }
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val pixels: Long get() = width.toLong() * height
    fun owns(x: Double, y: Double): Boolean = x >= left && x < right && y >= top && y < bottom
}

internal data class OcrTile(val core: PixelRect, val decode: PixelRect) {
    fun globalPoint(localX: Double, localY: Double): Pair<Double, Double> {
        require(localX.isFinite() && localY.isFinite() && localX in 0.0..1.0 && localY in 0.0..1.0)
        return Pair(decode.left + localX * decode.width, decode.top + localY * decode.height)
    }
    // Deterministic seam ownership, not a substitute for seam re-recognition of clipped text.
    fun ownsCentre(localX: Double, localY: Double): Boolean {
        val (x,y) = globalPoint(localX, localY)
        return core.owns(x,y)
    }
}

/** Plans sequential OCR region decodes. Caller must reserve model/native memory separately. */
internal object BoundedOcrTiles {
    fun plan(width: Int, height: Int, workingBytes: Long, estimatedBytesPerPixel: Int,
             maxSide: Int, overlap: Int, maxTiles: Int = 4096): List<OcrTile> {
        require(width in 1..100_000 && height in 1..100_000)
        require(workingBytes > 0 && estimatedBytesPerPixel >= 4 && maxSide in 1..100_000)
        require(overlap in 0..10_000 && maxTiles in 1..100_000)
        val pixels = workingBytes / estimatedBytesPerPixel
        val side = minOf(maxSide.toLong(), floor(sqrt(pixels.toDouble())).toLong()).toInt()
        require(side > overlap * 2) { "OCR tile budget too small for required overlap" }
        val step = side - overlap * 2
        val columns = (width.toLong() + step - 1) / step
        val rows = (height.toLong() + step - 1) / step
        require(columns * rows <= maxTiles) { "OCR tile count exceeds budget" }
        val tiles = ArrayList<OcrTile>((columns * rows).toInt())
        var top = 0
        while (top < height) {
            val bottom = minOf(height, top + step)
            var left = 0
            while (left < width) {
                val right = minOf(width, left + step)
                val core = PixelRect(left, top, right, bottom)
                val decode = PixelRect(maxOf(0,left-overlap), maxOf(0,top-overlap),
                    minOf(width,right+overlap), minOf(height,bottom+overlap))
                check(decode.pixels <= pixels)
                tiles += OcrTile(core, decode)
                left = right
            }
            top = bottom
        }
        return tiles
    }

    /** Resolution to preserve small characters, never upscale to imply recovered information. */
    fun requestedScale(estimatedCharacterHeightPx: Double, targetCharacterHeightPx: Double): Double {
        require(estimatedCharacterHeightPx.isFinite() && estimatedCharacterHeightPx > 0)
        require(targetCharacterHeightPx.isFinite() && targetCharacterHeightPx > 0)
        return (targetCharacterHeightPx / estimatedCharacterHeightPx).coerceAtMost(1.0)
    }
}

/** Actual luminance statistics, not a learned probability of document quality. */
internal data class LumaMetrics(val darkFraction: Double, val brightFraction: Double,
    val mean: Double, val contrast: Double, val laplacianVariance: Double)
internal object LumaQuality {
    fun measure(y: ByteArray, width: Int, height: Int, rowStride: Int,
                darkCut: Int = 16, brightCut: Int = 248): LumaMetrics {
        require(width in 3..4096 && height in 3..4096 && rowStride >= width)
        require((height-1).toLong()*rowStride + width <= y.size.toLong())
        require(darkCut in 0..255 && brightCut in darkCut..255)
        fun at(x: Int, row: Int): Int = y[row*rowStride+x].toInt() and 255
        var dark = 0L; var bright = 0L; var sum = 0.0; var squares = 0.0
        var lap = 0.0; var lapSquares = 0.0
        for (row in 0 until height) for (x in 0 until width) {
            val v = at(x,row)
            if (v <= darkCut) dark++
            if (v >= brightCut) bright++
            sum += v; squares += v.toDouble()*v
            if (x in 1 until width-1 && row in 1 until height-1) {
                val d = 4*v - at(x-1,row) - at(x+1,row) - at(x,row-1) - at(x,row+1)
                lap += d; lapSquares += d.toDouble()*d
            }
        }
        val n = width.toDouble()*height
        val inner = (width-2).toDouble()*(height-2)
        return LumaMetrics(dark/n,bright/n,sum/n,
            sqrt((squares/n - (sum/n)*(sum/n)).coerceAtLeast(0.0)),
            (lapSquares/inner - (lap/inner)*(lap/inner)).coerceAtLeast(0.0))
    }
}

/** Optional auto-capture guard; thresholds must be calibrated for a specific analysis pipeline. */
internal data class CapturePolicy(val minConfidence: Double, val maxMotion: Double,
    val minSharpness: Double, val stableMs: Long, val minFrames: Int, val maxGapMs: Long) {
    init {
        require(minConfidence.isFinite() && minConfidence in 0.0..1.0)
        require(maxMotion.isFinite() && maxMotion >= 0 && minSharpness.isFinite() && minSharpness >= 0)
        require(stableMs in 1..10_000 && minFrames in 2..120 && maxGapMs in 1..10_000)
    }
}
internal data class CaptureFrame(val monotonicMs: Long, val confidence: Double?,
    val motion: Double?, val sharpness: Double?, val validGeometry: Boolean,
    val exposureAcceptable: Boolean, val glareAcceptable: Boolean)
internal enum class CaptureDecision { WAIT, HOLD_STEADY, CAPTURE, LATCHED }
internal class StableCaptureGuard(private val policy: CapturePolicy) {
    private var lastTime: Long? = null
    private var start: Long? = null
    private var goodFrames = 0
    private var latched = false
    // Serialize on the camera analysis owner; don't feed callbacks from concurrent streams.
    fun onFrame(f: CaptureFrame): CaptureDecision {
        require(f.monotonicMs >= 0)
        val previous = lastTime
        if (previous != null && f.monotonicMs <= previous) return if (latched) CaptureDecision.LATCHED else CaptureDecision.WAIT
        lastTime = f.monotonicMs
        if (latched) return CaptureDecision.LATCHED
        if (previous == null || f.monotonicMs - previous > policy.maxGapMs) resetStreak()
        val valid = f.validGeometry && f.exposureAcceptable && f.glareAcceptable &&
            f.confidence?.let { it.isFinite() && it in policy.minConfidence..1.0 } == true &&
            f.motion?.let { it.isFinite() && it in 0.0..policy.maxMotion } == true &&
            f.sharpness?.let { it.isFinite() && it >= policy.minSharpness } == true
        if (!valid) { resetStreak(); return CaptureDecision.WAIT }
        if (start == null) start = f.monotonicMs
        goodFrames = (goodFrames+1).coerceAtMost(policy.minFrames)
        if (goodFrames >= policy.minFrames && f.monotonicMs - checkNotNull(start) >= policy.stableMs) {
            latched = true
            return CaptureDecision.CAPTURE
        }
        return CaptureDecision.HOLD_STEADY
    }
    private fun resetStreak() { start = null; goodFrames = 0 }
    /** Call only on explicit re-arm/new page confirmation, never merely on a timer. */
    fun rearmForNextPage() { latched = false; lastTime = null; resetStreak() }
}

/** Database transaction must compare this stamp atomically with the live page and active request. */
internal data class RecognitionStamp(val pageId: String, val rasterRevision: String,
    val redactionRevision: String, val requestId: String) {
    init { require(listOf(pageId,rasterRevision,redactionRevision,requestId).all { it.isNotBlank() }) }
    fun mayCommit(live: RecognitionStamp): Boolean = this == live
}
'''

SOURCES['app/src/test/java/com/example/scanpro/quality/QualityPrimitivesTest.kt'] = r'''package com.example.scanpro.quality

import org.junit.Assert.*
import org.junit.Test

class QualityPrimitivesTest {
    @Test fun tilesPartitionAndStayWithinBudget() {
        val tiles = BoundedOcrTiles.plan(4000, 18000, 16_000_000, 12, 1600, 100)
        assertEquals(72_000_000L, tiles.sumOf { it.core.pixels })
        assertTrue(tiles.all { it.decode.pixels * 12 <= 16_000_000 })
        for (y in 0 until 18000 step 97) for (x in 0 until 4000 step 113) {
            assertEquals(1, tiles.count { it.core.owns(x+.5,y+.5) })
        }
    }
    @Test fun mappingAndTinyBudget() {
        val tile = OcrTile(PixelRect(10,10,90,90),PixelRect(0,0,100,100))
        assertEquals(Pair(50.0,50.0),tile.globalPoint(.5,.5))
        assertFalse(tile.ownsCentre(.95,.5))
        assertEquals(1.0, BoundedOcrTiles.requestedScale(9.0,24.0),0.0)
        assertThrows(IllegalArgumentException::class.java) { BoundedOcrTiles.plan(100,100,64,4,100,4) }
    }
    @Test fun luminanceUsesStrideAndDetectsFlatImages() {
        val flat = LumaQuality.measure(ByteArray(20) { 127 },3,4,5)
        assertEquals(127.0,flat.mean,0.0); assertEquals(0.0,flat.laplacianVariance,0.0)
        val pattern = ByteArray(25) { i -> if ((i+i/5)%2==0) 0 else 255.toByte() }
        assertTrue(LumaQuality.measure(pattern,5,5,5).laplacianVariance > 0)
    }
    @Test fun captureNeedsContinuousEvidenceAndExplicitRearm() {
        val guard = StableCaptureGuard(CapturePolicy(.8,.02,20.0,400,3,200))
        fun frame(t:Long,valid:Boolean=true)=CaptureFrame(t,.9,.01,30.0,valid,true,true)
        assertEquals(CaptureDecision.HOLD_STEADY,guard.onFrame(frame(0)))
        assertEquals(CaptureDecision.WAIT,guard.onFrame(frame(100,false)))
        assertEquals(CaptureDecision.HOLD_STEADY,guard.onFrame(frame(200)))
        assertEquals(CaptureDecision.HOLD_STEADY,guard.onFrame(frame(400)))
        assertEquals(CaptureDecision.CAPTURE,guard.onFrame(frame(600)))
        assertEquals(CaptureDecision.LATCHED,guard.onFrame(frame(800)))
        guard.rearmForNextPage()
        assertEquals(CaptureDecision.HOLD_STEADY,guard.onFrame(frame(900)))
        assertEquals(CaptureDecision.HOLD_STEADY,guard.onFrame(frame(1400))) // gap resets
    }
    @Test fun staleRevisionCannotCommit() {
        val a=RecognitionStamp("p","r1","m1","q1")
        assertTrue(a.mayCommit(a.copy()))
        assertFalse(a.mayCommit(a.copy(requestId="q2")))
        assertFalse(a.mayCommit(a.copy(redactionRevision="m2")))
        assertFalse(a.mayCommit(a.copy(rasterRevision="r2")))
    }
}
'''

SOURCES['docs/quality/QUALITY_LAB.md'] = r'''# ScanPro Ultimate V2: premium quality laboratory

This extends A-D, not a licence to bypass coordination. The branch already has a scan
quality plan, detector benchmark, curved-page implementation and an active release
freeze. Keep this entire pack outside Git until coordinator approval. Do not alter
scripts/scan-bench/** or the other agents' owned scanner, image, data or PDF files.
No new native model is shipped by this pack. No network, accounts or telemetry.

## 1. Establish evidence before changing models

- Benchmark the current ScanPro APK first. Pin commit, exact APK SHA-256 and settings.
- Optionally benchmark MakeACopy and other legally installed scanners on the same
  fixtures, scripts, settings and devices. Do not claim a ranking from unmatched tests.
- Use at least one physical phone for each of low_mid, mainstream, flagship and
  large_screen. Repeat runs at least three times, fixed thermal protocol and power
  conditions. Collect cold model load separately from warm recognition, and record
  model/dictionary versions in the run notes. Do not benchmark on the shared phone
  without the board claim. Never run connectedDebugAndroidTest on that phone.
- Split by *source document*, not by augmentation. Keep training/tuning and held-out
  acceptance sets separate. Source IDs must group variants. Include consenting or
  synthetic examples of every difficult condition; no real identity or banking data.
- Freeze the corpus and policy before looking at candidate results. Have a separate
  reviewer check annotations, rights and ground truth. The SHA-256 lock does not prove
  quality, truth, independence or rights. Duplicate file bytes cannot count as independent.
- Keep raw documents, OCR and evidence logs outside Git. Output reports contain numbers,
  commit IDs and pseudonymous device IDs, not OCR text or private paths.

## 2. Commands

    python3 ScanPro_WorldClass.py emit --out /tmp/scanpro-v2
    python3 ScanPro_WorldClass.py quality-lock --manifest corpus.json --corpus /private/corpus --out /tmp/locked
    python3 ScanPro_WorldClass.py quality-score --manifest /tmp/locked/corpus.lock.json --corpus /private/corpus --candidate /private/new.json --baseline /private/old.json --candidate-artifact /private/new.apk --baseline-artifact /private/old.apk --candidate-evidence /private/new-evidence --baseline-evidence /private/old-evidence --out /tmp/quality-report

Use the schema examples in this directory. They are illustrative, not measured data.
The original `inventory`, `catalog`, `emit` and `selftest` commands still work.
A `--policy` path can specify a separately reviewed, pre-registered policy. Its hash is
recorded and the report identifies whether it is the supplied default. Do not relax a
threshold after a failed run just to get a green report. Exit 2 means numeric/evidence
gates failed. Exit 1 means invalid/missing inputs. No report ever grants release approval.

## 3. Benchmark adapter contract (must implement against the current app)

Collect one row per device/case/repetition. The evaluator does not drive the Android
app or infer OCR values. Implement adapters in a new, approved test-only area, or use
existing scan quality scripts without editing them. Reconcile results independently.
The run JSON must use the locked manifest's canonical hash printed by quality-lock.
Commit is the source commit; artifact SHA is checked against the actual local APK.
For every row, store a relative evidence path and SHA-256 of a local log or evidence
manifest. Preserve raw measurements and failure logs. Hashing a log proves only byte
identity, not that the measurements are correct. Review actual artifacts and evidence.
Use a monotonic clock (elapsedRealtimeNanos on Android), measure actual peak total PSS
(MiB) throughout the operation, not a single pre/post sample. Define model-warm OCR,
analysis-frame detection and single-page export latencies consistently. Stress latency
is whole operation duration. Repetitions use identical settings and include failures.
The same protocol_id, devices, repeats and settings are required for both runs; settings
must describe common measurement settings, not candidate-specific model identities.
Use separate metadata notes for engine/model identity. Do not choose only successful trials.

Kinds and their `truth` / row `output` contracts:

| Kind | Truth | Output from independent measurement |
|---|---|---|
| ocr | text, optional fields map | text, optional fields map; exact extracted values |
| document | quad TL/TR/BR/BL, width, height | quad in the same normalised upright coordinates, or null |
| blank | {} | quad or null, capture_count |
| capture | should_capture | capture_count, moving_captures, stable_to_capture_ms when expected and captured |
| dewarp | line_count | lines, each an array of >=3 independently traced [x,y] points spanning >=30% page width |
| pdf | words [{text,box}] | ordered words and boxes from independent extraction, all_text_invisible |
| security | canaries [unique synthetic markers] | observed_text plus checks map: true means a leak was detected |
| stress | pages >=100 | completed_pages, integrity_ok (true only after independent checks) |

All coordinates are normalised top-left in the corresponding image or PDF page, boxes
are [left,top,right,bottom]. For PDF use the full final PDF page (including margins),
not OCR source-image coordinates. Assert render mode 3 using content-stream inspection,
verify extraction with PDFBox and a second independent reader, and compare rendered
pixels to the expected visible raster; this last check needs manual/adapter review.
For security, test `pdf_text`, `pdf_objects`, `pdf_raster`, `search_index`,
`derived_intelligence`, `share_export`, `stale_export`, `cache`. Inspect PDF text extraction,
streams and embedded images, render/OCR redacted regions and verify caches/exports.
Do not simply report `false` for an untested surface. Test crop, rotation, correction,
failed OCR and racing export/edit operations. A detected leak is always release-blocking.
Stress tests must include cancellation, low storage, process death, reopen, reorder,
export and integrity checks. No crash, ANR, OOM or unexpected failure may be ignored.
Expected controlled cancellation belongs in separate lifecycle tests, not success rows.

## 4. What the scorer actually calculates

NFC Unicode code-point CER; whitespace-token WER only for applicable scripts; exact
critical-field errors; convex quadrilateral IoU and corner error normalised by the
pixel diagonal (misses score as error); no-document detection/capture rate; stable
capture latency; worst horizontal line range; ordered PDF word and box errors; visible
text errors; redaction/security failures; stress integrity failures; nearest-rank p95;
peak PSS. Per-device strata prevent strong Latin results masking weak Indic or CJK.
Stratified paired cluster bootstrap (source-document means, deterministic seed) reports
an upper 95th percentile on candidate-minus-baseline changes for selected metrics.
This is a screening bound, not a universal statistical guarantee. Multiple comparisons,
small samples, correlated captures and hand-selected fixtures require independent review.
CER is not grapheme error rate; WER is not used for Chinese/Japanese/Korean. For multilingual
expansion, add per-script rules and independent ground truth rather than mixing languages.
Report includes no invented confidence, arbitrary weighted ranking or made-up speedups.

## 5. Candidate runtime improvements (post-freeze and owner approval)

`quality/QualityPrimitives.kt` is dependency-free Kotlin, not yet wired into the app.
It contains a bounded tile planner, deterministic core ownership, local-to-global
coordinate conversion, luma/contrast/Laplacian metrics, a fail-closed stable capture
latch and an exact recognition revision stamp. The planner bounds *estimated tile
working memory*, not total process PSS. Use region decodes and sequential inference;
never decode the giant full raster just to crop tiles. Account separately for models,
OpenCV Mats, copies, native buffers, renderer and UI. Use measured estimates and an
explicit allocation budget. On budget exhaustion fail clearly or request smaller tiles.
Tile overlap must exceed the tested text-line height; core-centre assignment alone can
lose words detected differently across seams. Re-recognise seam-crossing regions and
validate reading order, deduplication and polygon reprojection. Do not enable until the
full corpus demonstrates non-regression. Luma values are not glare or confidence
probabilities; calibrate thresholds against labelled device-specific data. Preserve
manual shutter and existing accessibility. Feed capture guard a measured corner motion,
geometry/confidence and exposure/glare checks from the existing detector; do not invent
confidence. Only the current camera owner can wire this up. RecognitionStamp must be
compared inside the same DB transaction as result/index publication, not outside it.

## 6. Advanced follow-on work for coordinator queue, not bundled implementations

1. P0: immutable rendered revision, redaction revision and request stamps throughout
   OCR/search/PDF; secure raster flattening; atomic output publication; independent
   PDF extraction and object checks. Complete R185/R186 before PdfExporter ownership.
2. P0: release licence inventory, pinned dependencies/model checksums, signed release
   APK/AAB inspection, full offline notices. Do not ship unapproved DocQuadNet weights.
3. P1: adaptive OCR with small-print tiling, line-orientation and reading-order tests;
   per-engine calibrated confidence and selective alternate recognition of uncertain
   regions. Preserve critical invoice values and identifiers, never auto-hallucinate.
4. P1: multilingual validation, bidirectional/combining-mark/Unicode extraction and
   region-level corrections; optional locally installed legally approved model packs.
5. P1: compare existing detector and approved neural candidate on held-out scenes;
   no contour/model should force a crop without credible evidence. Assess border loss.
6. P1: reuse existing curve mesh; independently measure text-line straightness and
   character aspect-ratio preservation. Compare preview/final transformations.
7. P2: memory-aware job scheduling, cold-start and thermal profiling, per-page recovery,
   image fidelity (stamps/colour/faint text), compression quality/size curves, jank and
   accessibility at 200% text size, tablet/foldable layout and TalkBack. Add separate
   product-specific gates for these measurements before claiming coverage.
8. P2: only adopt upstream PaddleOCR/NCNN/other models after provenance and exact
   model compatibility audit. Existing working engine remains fallback. Do not copy
   models just because repository source is open-source. No cloud recognition.

## 7. Release process

Follow the existing docs/testing/SCAN_QUALITY_TEST_PLAN.md and coordination board. The quality
score is additive: still run existing scanner benchmark, Gradle unit/Robolectric tests,
UI layout checks, lint, release shrinker build, permissions/Play checks and phone pass.
Reserve F number and task ownership before edits. One task per approved session. Use
only claude/awesome-clarke-ussjo3. Run `./gradlew :app:testDebugUnitTest :app:lintDebug
-Dorg.gradle.jvmargs=-Xmx3g -Pscanpro.testHeap=3g --max-workers=2` once per completed batch
under the Gradle claim. Update audit, architecture (if changed), handoff and build docs.
Never claim results that have not run. Keep the feature freeze; submit candidate evidence
to the coordinator. No automatic branches, PRs, pushes or edits to protected paths.
'''

SOURCES['docs/quality/corpus.example.json'] = json.dumps({'schema':2,'corpus_id':'example-not-measured','cases':[
    {'id':'clean-latin-001','source_id':'source-001','kind':'ocr','script':'Latin','condition':'clean',
     'input':'replace-with-local-image.png','rights':'REPLACE with documented rights','truth':{'text':'Example invoice\nTotal 123.45'}}
]},indent=2)+'\n'
SOURCES['docs/quality/run.example.json'] = json.dumps({'schema':2,'corpus_sha256':'REPLACE','commit':'REPLACE','artifact_sha256':'REPLACE',
    'engine':'example','protocol_id':'warm-v1','settings':{'network':'disabled','measurement':'warm model; fixed input'},
    'physical_device':False,'release_build':False,'synthetic_demo':True,'repeats':1,
    'devices':{'phone-a':{'class':'mainstream','model':'REPLACE','android':'REPLACE','abi':'arm64-v8a','ram_mib':0,
                           'camera_resolution':'REPLACE','thermal_protocol':'REPLACE'}},
    'rows':[{'device':'phone-a','case':'clean-latin-001','repeat':0,'status':'ok','latency_ms':0,'peak_pss_mib':0,
             'evidence':{'path':'replace-with-local-log.json','sha256':'REPLACE'},'output':{'text':'EXAMPLE, NOT MEASUREMENT'}}]
},indent=2)+'\n'

class QualityTests(unittest.TestCase):
    def test_levenshtein_and_unicode(self):
        self.assertEqual(edit_distance('kitten','sitting'),3)
        self.assertEqual(edit_distance('prefixcatend','prefixdogend'),3)
        self.assertEqual(edit_distance('','abcd'),4)
        self.assertEqual(text_metrics('café','cafe\u0301','Latin')['cer'],0)
        self.assertEqual(text_metrics('नमस्ते','नमस्ते','Devanagari')['wer'],0)
        self.assertNotIn('wer',text_metrics('中文','中','Chinese'))
        self.assertGreater(text_metrics('x','abc','Latin')['cer'],1)
    def test_geometry(self):
        a=quad([[0,0],[1,0],[1,1],[0,1]])
        b=quad([[0,0],[.5,0],[.5,1],[0,1]])
        c=quad([[.6,0],[1,0],[1,1],[.6,1]])
        self.assertAlmostEqual(quad_iou(a,b),.5)
        self.assertAlmostEqual(quad_iou(b,c),0)
        self.assertAlmostEqual(quad_iou(a,a),1)
        with self.assertRaises(ValueError): quad([[0,0],[1,1],[1,0],[0,1]])
    def test_case_scoring(self):
        def row(output): return {'latency_ms':1,'peak_pss_mib':1,'status':'ok','output':output}
        c={'kind':'dewarp','truth':{'line_count':1}}
        self.assertAlmostEqual(score_case(c,row({'lines':[[[0,.2],[.5,.205],[1,.2]]]}))['line_deviation'],.005)
        self.assertEqual(score_case(c,row({'lines':[]}))['line_deviation'],1)
        c={'kind':'document','truth':{'quad':[[0,0],[1,0],[1,1],[0,1]],'width':100,'height':200}}
        self.assertEqual(score_case(c,row({'quad':None}))['miss'],1)
        c={'kind':'pdf','truth':{'words':[{'text':'नमस्ते','box':[.1,.1,.2,.2]},{'text':'中文','box':[.3,.1,.4,.2]}]}}
        o={'words':list(reversed(c['truth']['words'])),'all_text_invisible':True}
        self.assertEqual(score_case(c,row(o))['pdf_text_error'],1)
        c={'kind':'security','truth':{'canaries':['SYNTHETIC_SECRET']}}
        o={'checks':{k:False for k in SECURITY_SURFACES},'observed_text':'SYNTHETIC_SECRET'}
        self.assertEqual(score_case(c,row(o))['security_failure'],1)
        o['observed_text']='none'; o['checks']['pdf_objects']=True
        self.assertEqual(score_case(c,row(o))['security_failure'],1)
        del o['checks']['pdf_objects']
        with self.assertRaises(ValueError): score_case(c,row(o))
    def test_quantile_and_bootstrap(self):
        self.assertEqual(quantile(list(range(1,21)),.95),19)
        self.assertAlmostEqual(paired_upper([.2]*10,100),.2)
    def test_no_nonfinite_or_duplicate_json(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'bad.json'
            for s in ('{"a":1,"a":2}','{"x":NaN}'):
                p.write_text(s)
                with self.assertRaises(ValueError): read_json(p)
    def test_lock_and_reject_changed_file(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'sample'; p.write_bytes(b'synthetic')
            c={'schema':2,'corpus_id':'test','cases':[{'id':'c','source_id':'a','script':'Latin','condition':'clean','kind':'ocr',
                'truth':{'text':'abc'},'rights':'synthetic','input':'sample'}]}
            lock_corpus(c,d)
            p.write_bytes(b'changed')
            with self.assertRaises(ValueError): lock_corpus(c,d,True)
            with self.assertRaises(ValueError): local_file(d,'../not-allowed')
    def test_complete_run_and_fail_closed_report(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); cases=[]
            for i in range(2):
                (root/f'case{i}').write_text('fixture'+str(i))
                cases.append({'id':f'c{i}','source_id':f's{i}','kind':'ocr','script':'Latin','condition':'clean',
                              'truth':{'text':'abc'},'rights':'synthetic','input':f'case{i}'})
            manifest=lock_corpus({'schema':2,'corpus_id':'unit-test','cases':cases},root)
            (root/'log').write_text('synthetic evidence'); evidence={'path':'log','sha256':sha_file(root/'log')}
            run={'schema':2,'corpus_sha256':canonical_hash(manifest),'commit':'a'*40,'artifact_sha256':'b'*64,
                 'engine':'demo','protocol_id':'p','settings':{'test':True},'repeats':1,'physical_device':False,
                 'release_build':False,'synthetic_demo':True,'devices':{'phone':{'class':'mainstream','model':'test',
                 'android':'test','abi':'test','ram_mib':1,'camera_resolution':'test','thermal_protocol':'test'}},
                 'rows':[{'device':'phone','case':c['id'],'repeat':0,'evidence':evidence,'status':'ok','latency_ms':1,
                          'peak_pss_mib':1,'output':{'text':'abc'}} for c in cases]}
            cs=run_scores(run,manifest,root)
            policy=dict(QUALITY_POLICY,device_classes=['mainstream'],min_repeats=1,
                        rules=[rule('ocr','Latin','clean',2,cer__mean=0)],bootstrap_samples=100,
                        latency_by_class={'mainstream':{'ocr':10}})
            report=make_quality_report(manifest,run,run,cs,cs,policy)
            self.assertFalse(report['meets_numeric_gates']); self.assertFalse(report['release_approved'])
            self.assertTrue(all(g['pass'] for g in report['gates'] if 'provenance attestation' not in g['name']))
            # Synthetic data remain synthetic; we only exercise coverage/failure branches.
            worse={k:dict(v,cer=.3) for k,v in cs.items()}
            report=make_quality_report(manifest,run,run,worse,cs,policy)
            self.assertTrue(any(not g['pass'] and 'paired cer' in g['name'] for g in report['gates']))
            run['rows'].pop()
            with self.assertRaises(ValueError): run_scores(run,manifest,root)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command')
    p = commands.add_parser('emit', help='Extract all candidate code and documentation outside Git')
    p.add_argument('--out', required=True); p.set_defaults(fn=emit)
    p = commands.add_parser('inventory', help='Resolve actual release dependencies and inspect APK/AAB archives')
    p.add_argument('--repo', required=True); p.add_argument('--out', required=True)
    p.add_argument('--artifact', action='append', required=True, help='Repeat for all APK splits, or use AAB')
    p.add_argument('--offline', action='store_true', help='Use Gradle offline mode')
    p.add_argument('--confirm-coordination', action='store_true', help='Confirm you own the Gradle slot')
    p.set_defaults(fn=inventory)
    p = commands.add_parser('catalog', help='Generate complete offline licence assets from reviewed evidence')
    p.add_argument('--inventory', required=True); p.add_argument('--evidence', required=True); p.add_argument('--out', required=True)
    p.set_defaults(fn=catalog)
    p = commands.add_parser('quality-lock', help='Hash and validate a private benchmark corpus')
    p.add_argument('--manifest', required=True); p.add_argument('--corpus', required=True)
    p.add_argument('--out', required=True); p.set_defaults(fn=quality_lock)
    p = commands.add_parser('quality-score', help='Score paired baseline/candidate evidence; fail closed')
    for name in ('manifest','corpus','candidate','baseline','candidate-artifact','baseline-artifact',
                 'candidate-evidence','baseline-evidence','out'):
        p.add_argument('--'+name,required=True)
    p.add_argument('--policy'); p.set_defaults(fn=quality_score)
    commands.add_parser('selftest', help='Run Python tooling tests (not Android tests)')
    args = parser.parse_args()
    if args.command == 'selftest':
        result = unittest.TextTestRunner(verbosity=2).run(unittest.TestSuite([unittest.defaultTestLoader.loadTestsFromTestCase(c) for c in (BundleTests, QualityTests)]))
        return 0 if result.wasSuccessful() else 1
    if not args.command:
        parser.print_help(); return 0
    try:
        return args.fn(args) or 0
    except (OSError, ValueError, RuntimeError, KeyError, TypeError, OverflowError, subprocess.CalledProcessError) as exc:
        print('STOP: ' + str(exc), file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
