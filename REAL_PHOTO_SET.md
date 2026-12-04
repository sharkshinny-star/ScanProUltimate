# Real-photo set: what to photograph and how (T75)

One page for the owner and the Mac agent. The goal is about 40 real pages, photographed the way a person really
scans, so the cloud agents can tune the page finder and the filters on real photos instead of generated scenes
(R81, R56, R25, R84, R59; `PHONE_PASS.md` S20; `RELEASE_PLAN.md` phase 2 item 2).

## 1. What to photograph (41 set-ups)

Tick each line as you go. A "set-up" is one page in one situation; vary the page and the desk where the line has
more than one.

| # | Scene | Count | Notes |
|---|---|---|---|
| 1 | A4 letter or printed page | 5 | flat and square; slightly tilted; on a wooden desk; held in one hand; curled at one edge |
| 2 | Receipt | 4 | long and narrow; crumpled; on a dark surface; on a white surface |
| 3 | Book spread | 4 | two pages open; thick book with a curved spine; thin book; held open by a hand at the sides |
| 4 | ID card | 3 | **a sample, expired or blank card only**, no real personal data; on wood; on a patterned surface; in ID card mode's guide |
| 5 | Glossy magazine page | 3 | with a window or lamp reflection; without; a full-page photo |
| 6 | Whiteboard | 2 | marker writing; a slight angle |
| 7 | Handwritten note | 3 | pen on lined paper; pencil on plain paper; a sticky note |
| 8 | Coloured paper | 2 | a coloured sheet (yellow or blue) with text; a coloured form |
| 9 | Dark room | 2 | one dim lamp; a page lit only by a screen or a phone torch |
| 10 | Hard shadow | 3 | the hand's shadow across the page; a window frame shadow; the phone's own shadow |
| 11 | White page on a white table | 2 | the hardest case for edges: even light and uneven light |
| 12 | Page on a patterned table | 2 | tablecloth, patterned mat or wood grain |
| 13 | A finger over a corner | 2 | one over a corner, one along an edge, as people really hold a page |
| 14 | A page cut off by the frame | 2 | one corner outside the picture; one side outside the picture |
| 15 | Glare | 2 | a bright reflection band across a laminated or coated page |

Total 41. Do not pose or tidy: leave the desk as it is, with a cup, a laptop, a phone or a keyboard in view for at least
a third of them (the finder must ignore clutter).

## 2. How to take them

- **With ScanPro's camera (the set that counts):** the **debug build** (`com.scanpro.app.debug`, installed as in
  `PHONE_PASS.md` S92), because only the debug build lets the Mac read the raw source pages back (section 5). At normal distance (about an arm's
  length, the page filling most of the picture), the way you would scan. Take the photo yourself with the shutter;
  do not retake because the outline looked wrong, that is the point. Use Auto mode unless the line says ID card.
- **With the phone's own camera (optional, at least 10 of the 41):** the same set-up, same distance, straight after
  the ScanPro photo. The picture is a plain JPEG, so the same page finder can be run on it and compared.
- One take per set-up. If the photo is blurred by your hand, retake once and keep only the retake.
- Write down, per set-up, only what you cannot see in the photo: the light (daylight, lamp, dark) and the surface.

## 3. Privacy (read before the first photo)

- **Non-private documents only:** printed pages you own, a blank or sample form, a receipt with the name and card
  digits covered or from a shop you do not mind, a sample or expired ID card. No bank statements, letters with your
  address, real IDs, other people's documents or faces.
- **Never committed to git.** The photos live only on the Mac, outside the repository, and are not uploaded to any
  service or sent to any cloud agent. Only the anonymised numbers (section 5) are committed.
- Delete a photo you realise is private, from the phone and from the Mac, before running anything.

## 4. File names and where to put them

- Folder on the Mac: `~/ScanProRealPhotos/` (outside the repository; check `git status` in the repository shows
  nothing from it).
- Name: `NN_scene_camera_take.jpg`, with `NN` the set-up number from 01 to 41, `scene` from the table (`letter`,
  `receipt`, `book`, `id`, `glossy`, `whiteboard`, `handwriting`, `coloured`, `dark`, `shadow`, `whitetable`,
  `pattern`, `finger`, `cutoff`, `glare`), `camera` `scanpro` or `phone`, `take` `a`.
  Example: `07_receipt_scanpro_a.jpg`, `07_receipt_phone_a.jpg`.
- Keep the original JPEG untouched (no cropping, no filters, no editing, no AirDrop re-compression: use a cable and
  `adb pull`, or the Files transfer).
- Plain English names only: no dates, places or people in a file name.

## 5. What the Mac agent runs

1. Set the phone up as in `PHONE_PASS.md` S01–S06 and claim it on the board. The photos are shot with the debug app, so
   install it as in S92 (`driver.sh build-start :app:installDebug :app:installDebugAndroidTest`, then `build-wait 75`).
2. Pull the photos into `~/ScanProRealPhotos/` and check the names with `ls`. The phone camera's JPEGs come with
   `adb pull` from `/sdcard/DCIM/Camera/`. ScanPro's raw source pages are in the debug app's private storage and are read
   with `run-as`: `.claude/skills/run-scanproultimate/driver.sh pull-raw 40` copies the raw source JPEGs of the newest 40 pages (the capture as saved, before crop, filter or rotation; debug build only) into `~/ScanProRealPhotos/` as `raw_<page id>.jpg`, skipping any already there; a second argument gives another folder. Same thing by hand: `adb exec-out run-as com.scanpro.app.debug sh -c 'ls -t files/documents/*/source/*.jpg | head -n 40'` lists them and `adb exec-out run-as com.scanpro.app.debug cat <path> > raw.jpg` copies one. EXIF rotation, if any, is kept and the bench applies it.
3. Detector on the real photos, on the desktop (no phone needed):
   ```bash
   cd scripts/scan-bench
   gradle -q run --args="images=$HOME/ScanProRealPhotos out=$HOME/ScanProRealPhotos/classical.jsonl"
   ```
   This runs the detector the way the app treats a captured photo (see `scripts/scan-bench/README.md`).
4. **Ingest, labelling and scoring: the exact commands are added here when T2 pushes the T76 tools in
   `scripts/scan-bench`.** Until then record by hand, for each photo, what `PHONE_PASS.md` S20 asks: outline found
   untouched (yes/no), crop correct (yes/no), best filter, quality warnings shown.
5. On the phone, `driver.sh bench` still runs the generated-scene benchmark (S92); run it before and after any
   detector change so the two numbers can be compared.
6. Commit **only** the anonymised numbers: the results table (scene, camera, found/not found, IoU and corner error
   if labelled) with the file names above, no images, no personal data, `[skip ci]`. Never `git add` the photo folder.
7. Post the summary on the board; the coordinator turns the failures into fix tasks.
