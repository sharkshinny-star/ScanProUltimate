---
name: scanpro-resilience-auditor
description: Audits ScanPro for atomic file I/O safety, crash resilience, undo/redo failure recovery, security boundary state synchronization, multilingual Unicode text handling, and TalkBack accessibility semantics. Use when reviewing storage operations, data export/import, search indexing, folder lock transitions, and complex interactive Compose components.
metadata:
  author: ScanPro Team
  keywords:
  - data-integrity
  - crash-resilience
  - atomic-io
  - undo-redo
  - folder-lock
  - security-boundaries
  - multilingual-unicode
  - indic-matras
  - talkback-semantics
---

# ScanPro Resilience & Data Integrity Auditor

This skill provides comprehensive audit protocols for detecting subtle, adversarial, and edge-case defects that standard compiler and basic unit tests miss.

---

## 1. Atomic File I/O & Power-Loss Crash Safety

### Defect Pattern
Opening `FileOutputStream(destinationFile)` directly before compressing bitmaps, generating PDFs, or exporting backups immediately truncates existing files to 0 bytes on Linux/Android. If an OOM, disk-full error, or battery death occurs mid-write, data is permanently lost.

### Audit Checklist
- [ ] **Staging Pattern**: All destructive writes (`saveJpeg`, `saveSignature`, `writePackage`, `exportPdf`) must write to a sibling temporary file first (`File(parent, ".tmp_${UUID.randomUUID()}")`).
- [ ] **Disk Sync**: `fos.flush()` followed by `fos.fd.sync()` must be executed before closing to ensure buffers hit physical non-volatile flash storage.
- [ ] **Atomic Replacement**: Replace the target file using `tmpFile.renameTo(destinationFile)` (with safe fallback copy/delete for cross-device filesystems).
- [ ] **Clean Failure Cleanup**: Ensure `finally { if (tmpFile.exists()) tmpFile.delete() }` cleans up staging files on failure without touching the existing destination.

---

## 2. Undo / Redo & Failure-Injection State Invariants

### Defect Pattern
Removing an in-memory restoration token or undo cache item *before* the asynchronous disk write completes. If the disk write throws an I/O exception, the restored item is not saved, but the Undo state is wiped out, preventing user retry.

### Audit Checklist
- [ ] **Preserve Until Confirmed Commit**: Keep the in-memory undo record (e.g. `removedPages[documentId]`) retained until `save()` or `persist()` finishes successfully.
- [ ] **Idempotent Retry Guard**: If the user retries Undo after a transient failure, verify that the operation checks whether the page or entity is already installed to prevent duplicate entries.
- [ ] **Fault-Injected Unit Tests**: Unit tests for Undo/Redo must include at least one test where save is forced to throw an exception, asserting that the undo token remains viable for a subsequent retry.

---

## 3. Security Boundary & Privacy State Synchronization

### Defect Pattern
When a user unlocks a protected resource (e.g., a locked private folder), enters multi-select mode or performs an asynchronous action, and the security boundary relocks (via manual lock, timer, or app backgrounding), the UI state or ViewModel retains stale document IDs.

### Audit Checklist
- [ ] **UI Selection Key Invalidation**: In Compose screens (`LibraryScreen`), tie `rememberSaveable` selection keys to the security state (e.g. `hiddenFolders.sorted().joinToString(",")`). Any folder lock transition must immediately reset active selections.
- [ ] **Authoritative ViewModel Verification**: Do not rely on UI visibility to enforce security. ViewModel methods (`moveToFolder`, `setFavorite`, `moveManyToTrash`, `combinePdfs`, `withFreshPdfs`) must re-validate `!FolderLock.hides(folderLock.hidden.value, doc.folderName)` on every target document before executing.
- [ ] **Zero-Leak Aggregations**: Ensure batch exports, PDF merges, or share intents exclude locked documents even if their IDs were supplied in the request.

---

## 4. Multilingual Unicode & Internationalization (i18n) Integrity

### Defect Pattern
Using simplistic regex like `[^\\p{L}\\p{N}]+` or discarding tokens shorter than 2 characters breaks international languages:
1. **Indic Scripts (Hindi, Bengali, Tamil, Telugu, etc.)**: Vowel marks (matras) are in the Unicode Mark category `\p{M}`, not Letter `\p{L}`. Stripping `\p{M}` dismantles syllables into disjoint consonants.
2. **CJK Scripts (Chinese, Japanese, Korean)**: Single characters represent entire words or concepts. Discarding length-1 tokens breaks CJK search completely.
3. **Numerics**: Single digits (e.g. finding invoice "#1" or room "5") must not be stripped.

### Audit Checklist
- [ ] **Unicode Mark Inclusion**: Text tokenizers and search queries must use `[^\\p{L}\\p{M}\\p{N}]+` to preserve combining diacritics and vowel marks.
- [ ] **Script-Aware Length Filtering**: Token length filters (`length >= 2`) must allow length-1 tokens if the character is a digit or non-Latin script:
  ```kotlin
  tokens.filter { it.length >= 2 || it.any { c -> c.isDigit() || c.code > 0x2E80 } }
  ```
- [ ] **Root Locale Lowercasing**: Always use `lowercase(Locale.ROOT)` or script-preserving case folding rather than system default locale for search indexing.

---

## 5. TalkBack Accessibility Semantics & Dynamic Font Scaling

### Defect Pattern
1. Interactive custom components built with `Box` and `Modifier.clickable` announce as generic "Button" in TalkBack rather than "Checkbox" or "Radio button".
2. Horizontal `Row` layouts for options, tags, or chips overflow and clip on screens with 200% font scaling or narrow displays.

### Audit Checklist
- [ ] **Toggleable Roles**: Multi-selection items (page chips, tag filters) must use `.toggleable(value = isSelected, role = Role.Checkbox, onValueChange = { ... })`.
- [ ] **Selectable Groups**: Mutually exclusive single-choice options (PDF quality presets, page orientation, color swatches) must wrap in `Modifier.selectableGroup()` and assign `Role.RadioButton`.
- [ ] **Adaptive Wrap with FlowRow**: Never use a fixed single-line `Row` for user-configurable chips or size options. Always use `FlowRow(horizontalArrangement = ..., verticalArrangement = ...)` to wrap gracefully when system font scaling is enlarged.
