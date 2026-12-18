# Review: Edit PDF round 2 (M1, W2-A, W2-B, W2-C, m1-m11), commits 3b87b0e2..d86d8627

Date 2026-12-18. Read-only review: no Gradle, no tests run, no device. Line numbers are at HEAD d86d8627.
Commits: c5f90bf3 (M1), 69cef7fc (W2-A), 8a0704f9 (m1-m4, m6, m7, m9), 2da738cc (W2-C), 3aff0baa (m10), b4bb8f58 (m11),
7e740643 (m5), bff5929a (lint), 4936afa3, 65ea90b9, 51911499, d86d8627 (W2-B, m8).

**Verdict: go for continued work; no-go for calling the round "privacy-complete" until M1 and M2 are fixed or recorded
open.** No blocker: no crash path was found, and the Hilt binding is provided. Two paths keep deleted words in the saved
file **without any warning** (M1, M2); both are new with this round's features and both have small fixes.

## Privacy (focus 1)

- **Inliner restore falls back to cover, and the user is told.** `inlineForms` (PdfTextEditor.kt:430-446) restores the
  page when inlining draws nothing, throws, or changes what the lines read. The glyphs then keep `ref == null`, the edit
  goes into `needsCover`, and the outcome counts it: preview notice `ep2_cover_inside_drawing`, save warning
  `ep2_covered` ("the old words are still in the file underneath"). Transparency groups, /OC forms, unbalanced forms and
  depth > 8 take the same path. OK.
- **/ScanProShaped leaks nothing.** The property list holds only Id, Size, Colour, Bold, Italic, X, Y
  (PdfTextEditor.kt:1847-1850; ShapedTextLayer `markLastStream` writes only /Id). Dropping a mark removes the shapes and
  the invisible text layer together (`rewrite`, :1101-1106). OK.
- **Temporary page rotation is restored in `finally`** (ShapedTextLayer `alongTheLine`), own and inherited /Rotate
  alike. OK.
- **Popups of deleted annotations are removed.** /IRT replies, the structure tree and the deleted dictionary itself are
  not handled: see M1.
- **A form drawn in on the edited page stays in other pages' resource dictionaries:** see M2.

## Findings

### M1 (major, privacy and data): a deleted or rewritten annotation stays in the file; moving a shape drops its comment
`PdfAnnotateTools.writeAnnotations` (PdfAnnotateTools.kt:584-627) takes the original out of /Annots, along with its
/Popup. It never touches the original dictionary, and `carryOver` (:629-634) copies only /T, /CreationDate and /NM.
- *Scenario A (privacy):* a Word-exported tagged PDF with a comment "Salary 85k" that has one reply. The user deletes
  the comment. The reply (a /Text annotation whose /IRT points at the original) still lists it, and so does the
  structure tree's OBJR. The full save writes every reachable object, so the deleted comment's /Contents and /RC are in
  the output. No warning is given.
- *Scenario B (data loss):* the user moves or recolours a rectangle, ellipse, line or ink stroke that carries a comment
  (/Contents, Popup). `readOne` reads no text for those kinds, so the rewritten annotation has no comment. The comment
  is silently lost, against the rule "never silently delete user data". The reply thread is also cut off: replies point
  at the old, invisible object.
- *Minimal fix:* after the drop loop, scrub each dropped original in place: remove /Contents, /RC, /AP, /Popup, /Subj,
  /T and /RichMedia. Any remaining reference (/IRT, OBJR, /Parent) then carries nothing. On a rewrite, copy the
  original's /Contents (when the item has no text of its own), /Subj and /RC into the new annotation, and set the /IRT
  of replies on that page to the new annotation. On a delete, remove the replies with it, or keep them and say so. Test:
  a note with a reply and a StructTreeRoot OBJR; delete it; the saved bytes do not contain the note's text.

### M2 (major, privacy): an inlined form stays reachable through resources other pages share
`PdfFormInliner.ownResources` (PdfFormInliner.kt:174-180) gives the edited page a shallow copy of its resources. Only
that copy loses the inlined form's name (:99-106), and the form object itself is never changed (by design, :33-35).
- *Scenario:* pages share one indirect /Resources dictionary, or inherit it from /Pages. Generators that keep one
  document-wide XObject dictionary do this (plausibly ReportLab and some N-up and overlay tools). Page 1 alone draws
  form Fm1, which holds "Phone 555 1234". The user deletes the phone number. Page 1 now has it cut, `covered == 0` and no
  warning. Page 2's resources, the original shared dictionary, still list Fm1, so the full save writes the form with the
  number in it.
- The test `aFormUsedOnTwoPagesChangesOnlyThePageEdited` covers a form that both pages *draw* (visible, and so
  acceptable). It does not cover one that is listed but not drawn.
- *Minimal fix:* after `inline`, take each form stream in `gone` and look for it, by identity, in every other page's
  /XObject resources (own and inherited). Where a page's content does not draw that name, give that page its own
  resources copy without it (the same copy-on-write as `ownResources`). Where another page does draw it, it is
  visible, so leave it, but add a note ("the same words remain on other pages that use this drawing"). Test: two pages
  share one /Resources; only page 1 draws the form; after deleting, the saved bytes do not contain the text.

### M3 (major, fidelity): patterns inside an inlined form change size and position
`rename` (PdfFormInliner.kt:265-272) moves a form's /Pattern resources to the page unchanged. By ISO 32000-1 §8.7.3.1,
a pattern used in a form XObject maps to the *form's* space (the CTM at the `Do`, times the form /Matrix). Once inlined,
it maps to the page's default space.
- *Scenario:* a page wrapped as a form scaled to 50% by an N-up or overlay tool (the audit's own example), with a
  gradient (shading pattern) or hatched (tiling pattern) fill. The user deletes a word in it. In pdfium, Acrobat and
  other conforming viewers, the gradient or hatch is now drawn at 2× scale and offset, even on parts nobody edited.
  `inlineForms`' check compares only text and positions, so it does not notice. The page is not restored, and no notice
  is given.
- *Minimal fix:* in `expand`, return null (the form is covered, as for groups) when the body uses a pattern: `scn`/`SCN`
  with a name the form's own /Pattern dictionary holds, at any depth. The full fix would copy each pattern with
  /Matrix = pattern × form matrix × CTM at the `Do`, which needs the CTM tracked. Test: a form at 0.5 scale with a
  shading pattern fill; delete a word; the form must be covered (or the render must be unchanged).

### m-a (minor, privacy, verified in code): Indic words in ancestors' /Alt survive a replacement
`words` and `squeeze` (PdfTextEditor.kt:1145, :1203) split at anything that is not `\p{L}`/`\p{N}`. Vowel signs and
virama (`\p{M}`) are therefore separators, and Hindi or Tamil words break into one-letter pieces. On a replacement,
`gone` (old pieces minus new pieces) is often empty. `mentions` then keeps an ancestor's /Alt or /ActualText holding
the old name: "சுரேஷ்" replaced by "ரமேஷ் சுந்தர்" leaves `gone` empty. The element's own alternatives are always
dropped, so only ancestors are affected. *Fix:* use `[^\p{L}\p{M}\p{N}]+`, and keep `isLetterOrDigit() ||
Character.getType(c) in NON_SPACING_MARK, COMBINING_SPACING_MARK` in `squeeze`. Add a Tamil test to `mentions`.

### m-b (minor, plausible, UX): stylus-only does not reject the palm
AnnotatePdfEditor.kt:770-781: any second pressed pointer turns the gesture into a pinch and clears the stroke, and
`pressed.first()` may be the palm. With stylus-only on, a palm resting on the screen while the pen draws cancels the
stroke or zooms. *Fix:* when `stylusOnly` and the gesture started with a stylus, ignore `PointerType.Touch` changes
(no pinch, and track the stylus pointer id). Needs a device check.

### m-c (minor): Save waits indefinitely, and a password-protected signed PDF is not warned about
PdfToolsScreen.kt:797-800 and OriginalPdfReplace.kt:121-126. There is no deadlock: `runCatching` makes every error
`false`, which ends the check. However, a slow provider (a large cloud file) keeps both Save buttons disabled with no
timeout. Also, `PDDocument.load` without the password throws for an encrypted signed PDF, so the answer is "not
signed" and no warning is shown. *Fix:* time out after a few seconds and treat it as signed (warn). Check with the
session's unlocked working copy, or with the password.

### m-d (minor): Sign mode loses the armed stamp and its Undo steps on process death
EditSignDraft.kt:314-317 persists `SignSnapshot(placements, emptyList())`. After the system ends the app, the stamps
come back but Undo is empty, and a stamp made but not yet placed is gone. *Fix:* persist `undo` (capped), as
MarkUpSnapshot does.

### m-e (minor, performance): costs that grow with the gesture
- `InkSmoothing.Live.preview` (InkSmoothing.kt:198-206) copies all kept samples (boxed `ArrayList<Float>`) and allocates
  the whole output array on every frame. Only the curve maths is bounded, so a long scribble churns the GC. *Fix:* keep
  the finished curve in a growable `FloatArray`, and recompute and append only the tail.
- Eraser: `eraseTrail = eraseTrail + …` and `inkTouched(eraseTrail)` on every event (AnnotatePdfEditor.kt:800-801) are
  quadratic over a long erase. *Fix:* test only the new segment against the strokes, and accumulate.
- Patch re-render (`WordReader.without`, AnnotatePdfViewModel.kt:129-149) runs on the word thread, not the main
  thread. But each selection change makes a full-page PDFBox render plus a full-page copy (about 7 MB each at 1100 px),
  and the old patched bitmap is left to the GC. Acceptable; recycle the previous copy when replaced.

## Verified OK (focus 2 and 3)

- **Hilt:** `SignatureLibrary` is `@Singleton class … @Inject constructor(@ApplicationContext …)`
  (SignatureLibrary.kt:18-19), so the binding exists. Dagger uses the full Kotlin constructor, and the default argument
  in EditPdfSessionViewModel.kt:60 serves tests only.
- **Inliner renaming:** Font, XObject, ExtGState and Shading are always renamed. ColorSpace, Pattern (scn/SCN last
  operand), Properties (BDC/DP named) and inline-image /CS are renamed only when the form's own dictionary holds the
  name, so families such as DeviceRGB are untouched. A clashing name gets `_fN`, and the same object keeps its name.
  Nested forms without /Resources use their caller's. Each category is copied for the page before the first write,
  shared dictionaries are never mutated, and the snapshot restore puts back /Contents and /Resources exactly. The order
  `q Matrix cm BBox re W n … Q` matches `Do`. Only M3 (patterns) is wrong.
- **Old session JSON:** `decode` defaults `source = -1` and `removed = false` when the fields are missing, and
  SignSnapshot is new. OK.
- **No duplicates:** each segment applies its own snapshot to its own base, and stepping back reopens on that base, so
  `source` indices always refer to the file they were read from.
- **Sign mode geometry:** `SignPdfEngine.stamp` maps the shown page (rotation and crop-box origin), as the Sign tool
  does. The stamp pictures live in the session folder and are filtered by existence on restore.
- **m10:** `saveStepFor` WAIT/WARN/SAVE; both buttons are disabled while checking; there is no deadlock (see m-c).
- **Strings:** strings_ep2_annot, strings_ep2_engine and strings_ep2_sign have the same names and placeholders in all
  six locales. `edit_session_mode_sign` and `ep2_sign_checking` are present in all six. British spelling holds.

## Not checked

- No test was run. No rendering of a real N-up, ReportLab or Word-with-comments file.
- m1-m4, m6 and m9 internals beyond m4's matching; the SignModePage layout; the full m5 and m11 paths.
- The device checks for W2-B (stylus, eraser, patch re-render) remain open.
